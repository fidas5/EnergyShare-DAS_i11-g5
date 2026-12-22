"""Report component availability without triggering a generation."""
import os
from threading import Lock

import httpx
from sqlalchemy import text

from app.extensions import db

_probe = Lock()


def check_database():
    try:
        db.session.execute(text("SELECT updated_at FROM conversations LIMIT 0"))
        db.session.execute(text("SELECT sources, lang, chunks_retrieved FROM messages LIMIT 0"))
        return True
    finally:
        db.session.rollback()


def check_index():
    from app.rag.vector_store import get_vector_store, read_manifest
    store = get_vector_store()
    count = store._collection.count()
    return count > 0 and count == read_manifest()["chunks_added"] and bool(store.similarity_search("energy", k=1))


def check_url(base, path):
    response = httpx.get(base.rstrip("/") + path, timeout=2, trust_env=False)
    response.raise_for_status()
    return response.json()


def check_ollama():
    data = check_url(os.getenv("OLLAMA_BASE_URL", "http://localhost:11434"), "/api/tags")
    model = os.getenv("OLLAMA_MODEL", "llama3")
    return any(item["name"] in {model, model + ":latest"} for item in data["models"])


def readiness():
    if not _probe.acquire(blocking=False):
        return {"status": "BUSY"}, 503
    try:
        issuer = os.getenv("KEYCLOAK_ISSUER", "http://localhost:8180/realms/energyshare")
        jwks = os.getenv("KEYCLOAK_JWK_SET_URI", issuer + "/protocol/openid-connect/certs")
        checks = {
            "database": check_database,
            "keycloak": lambda: bool(check_url(jwks, "")["keys"]),
            "ollama": check_ollama,
            "marketplace": lambda: isinstance(check_url(os.getenv("MARKETPLACE_BASE_URL", "http://127.0.0.1:8083"),
                                                         "/api/offers/available"), list),
            "monitoring": lambda: check_url(os.getenv("MONITORING_BASE_URL", "http://127.0.0.1:8082"),
                                              "/actuator/health")["status"] == "UP",
            "index_and_embeddings": check_index,
        }
        components = {}
        for name, check in checks.items():
            try:
                components[name] = "UP" if check() else "DOWN"
            except Exception:
                components[name] = "DOWN"
        ready = all(value == "UP" for value in components.values())
        return {"status": "UP" if ready else "DOWN", "components": components}, 200 if ready else 503
    finally:
        _probe.release()
