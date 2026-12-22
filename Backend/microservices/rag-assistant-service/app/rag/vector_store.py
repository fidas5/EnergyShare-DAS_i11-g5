
import os
import json
from functools import lru_cache
from pathlib import Path

from threading import RLock

_load_lock = RLock()


BASE_DIR = Path(__file__).resolve().parents[2]

KNOWLEDGE_BASE_DIR = BASE_DIR / "knowledge_base"
CHROMA_DB_DIR = Path(os.getenv("CHROMA_DB_DIR", BASE_DIR / "chroma_db"))

COLLECTION_NAME = "energyshare_kb"
EMBEDDING_MODEL = "sentence-transformers/all-MiniLM-L6-v2"


@lru_cache(maxsize=1)
def get_embeddings():
    from langchain_huggingface import HuggingFaceEmbeddings
    return HuggingFaceEmbeddings(
        model_name=EMBEDDING_MODEL,
        model_kwargs={"device": os.getenv("EMBEDDING_DEVICE", "cpu")},
        encode_kwargs={
            "normalize_embeddings": True
        }
    )


def read_manifest(project="energyshare"):
    path = CHROMA_DB_DIR / f"{project}.json"
    if not path.is_file():
        return {}
    return json.loads(path.read_text(encoding="utf-8"))


def open_collection(name, create):
    from langchain_chroma import Chroma
    return Chroma(collection_name=name, persist_directory=str(CHROMA_DB_DIR),
                  embedding_function=get_embeddings(), create_collection_if_not_exists=create)


@lru_cache(maxsize=2)
def active_collection(name):
    return open_collection(name, False)


def get_vector_store(project="energyshare"):
    manifest = read_manifest(project)
    if not manifest:
        raise RuntimeError("Index missing. Run python -m app.rag.load_data")
    with _load_lock:
        return active_collection(manifest["collection"])
