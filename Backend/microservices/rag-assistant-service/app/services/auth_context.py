"""Verify Keycloak access tokens independently of the gateway."""
import os
from functools import lru_cache

import jwt
from flask import g, jsonify, request
from jwt.exceptions import PyJWKClientConnectionError


@lru_cache(maxsize=4)
def key_client(uri):
    return jwt.PyJWKClient(uri, timeout=4, lifespan=300)


def authenticate():
    if request.method == "OPTIONS" or request.blueprint not in {"chat", "conversations"}:
        return
    auth = request.headers.get("Authorization", "")
    parts = auth.split()
    if len(parts) != 2 or parts[0].lower() != "bearer":
        return jsonify(error="Bearer token required"), 401, {"WWW-Authenticate": "Bearer"}
    token = parts[1]
    issuer = os.getenv("KEYCLOAK_ISSUER", "http://localhost:8180/realms/energyshare")
    uri = os.getenv("KEYCLOAK_JWK_SET_URI", issuer + "/protocol/openid-connect/certs")
    try:
        header = jwt.get_unverified_header(token)
        if header.get("alg") != "RS256" or not isinstance(header.get("kid"), str):
            raise jwt.InvalidTokenError()
        key = key_client(uri).get_signing_key_from_jwt(token)
        claims = jwt.decode(token, key.key, algorithms=["RS256"], issuer=issuer,
                            audience=os.getenv("KEYCLOAK_AUDIENCE", "energyshare-api"),
                            options={"require": ["exp", "iat", "sub", "aud", "iss"]})
    except PyJWKClientConnectionError:
        return jsonify(error="Keycloak unavailable"), 503
    except (jwt.PyJWTError, ValueError, TypeError, OverflowError):
        return jsonify(error="Invalid access token"), 401, {"WWW-Authenticate": "Bearer"}
    owner = claims["sub"]
    if not isinstance(owner, str) or not owner.strip() or len(owner) > 100:
        return jsonify(error="Invalid subject"), 401
    access = claims.get("realm_access")
    roles = access.get("roles") if isinstance(access, dict) else None
    if not isinstance(roles, list) or not ("USER" in roles or "ADMIN" in roles):
        return jsonify(error="Insufficient permissions"), 403
    g.owner = owner
    g.household = claims.get("household_id")
    g.access_token = token


def get_owner():
    return g.owner
