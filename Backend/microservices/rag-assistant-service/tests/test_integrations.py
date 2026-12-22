"""Exercise real signed tokens, Flask, SQLAlchemy and service HTTP contracts."""
import json
import os
import time
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import httpx
import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
from flask_migrate import upgrade
from sqlalchemy import inspect

from app import create_app
from app.extensions import db
from app.rag.chatbot import ask_question, supported_answer
from app.rag.surplus import CLARIFY, surplus_answer
from app.services.marketplace import listing_query
from tests.test_crud import BASE, CHAT, sqlite_integer


class AuthenticatedChat(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        cls.public = jwt.algorithms.RSAAlgorithm.to_jwk(cls.key.public_key(), as_dict=True)
        cls.public.update(kid="local", use="sig", alg="RS256")

    def setUp(self):
        self.enterContext(patch.dict(os.environ, KEYCLOAK_ISSUER="https://test.invalid",
                                     KEYCLOAK_AUDIENCE="energyshare-api", DEV_AUTH_ENABLED="true",
                                     MONITORING_BASE_URL="http://monitor.test"))
        self.enterContext(patch("jwt.PyJWKClient.fetch_data", return_value={"keys": [self.public]}))
        self.app = create_app(dict(TESTING=True, SQLALCHEMY_DATABASE_URI="sqlite://"))
        self.client = self.app.test_client()
        with self.app.app_context():
            db.create_all()

    def token(self, **overrides):
        claims = dict(iss="https://test.invalid", aud="energyshare-api", iat=int(time.time()),
                      exp=int(time.time()) + 60, sub="Alice", household_id="A",
                      realm_access={"roles": ["USER"]})
        claims.update(overrides)
        token = jwt.encode(claims, self.key, algorithm="RS256", headers={"kid": "local"})
        return {"Authorization": "Bearer " + token}

    def test_access(self):
        self.assertEqual(self.client.get(BASE).status_code, 401)
        for claims in [dict(aud="other"), dict(iss="other"), dict(exp=1), dict(sub="")]:
            self.assertEqual(self.client.get(BASE, headers=self.token(**claims)).status_code, 401)
        self.assertEqual(self.client.get(BASE, headers=self.token(realm_access={})).status_code, 403)
        self.assertEqual(self.client.get(BASE, headers=self.token(realm_access={"roles": ["ADMIN"]})).status_code, 200)
        first = self.client.post(BASE, headers=self.token(), json={}).json["conversation"]["id"]
        self.assertEqual(self.client.get(f"{BASE}/{first}", headers=self.token(sub="Bob")).status_code, 404)

    @patch("app.services.monitoring.httpx.get")
    def test_personal_history(self, get):
        headers = self.token()
        get.return_value = httpx.Response(200, request=httpx.Request("GET", "http://monitor.test"),
            json=dict(householdId="A", periodStart="2026-01-02", periodEnd="2026-01-02",
                      totalProductionKwh=12, totalConsumptionKwh=5, surplusKwh=7))
        result = self.client.post(CHAT, headers=headers, json=dict(
            question="Mon surplus le 2026-01-02 ?", lang="fr", household_id="B"))
        self.assertEqual(result.status_code, 200)
        self.assertIn("7 kWh", result.json["answer"])
        self.assertEqual(get.call_args.args[0], "http://monitor.test/api/energy/households/A/balance")
        self.assertEqual(get.call_args.kwargs["headers"], headers)
        url = BASE + "/" + str(result.json["conversation_id"])
        reply = self.client.get(url, headers=headers).json["messages"][-1]
        self.assertEqual(reply["lang"], "fr")
        self.assertEqual(reply["sources"], result.json["sources"])
        self.assertNotIn(headers["Authorization"], str(reply))

    @patch("app.services.monitoring.httpx.get")
    def test_monitoring_access_and_missing_data(self, get):
        body = dict(question="Quelle était ma consommation hier ?", lang="fr")
        self.assertEqual(self.client.post(CHAT, headers=self.token(household_id=None), json=body).status_code, 403)
        get.assert_not_called()
        get.return_value.status_code = 422
        self.assertIn("Aucun relevé", self.client.post(CHAT, headers=self.token(), json=body).json["answer"])
        get.return_value.status_code = 403
        self.assertEqual(self.client.post(CHAT, headers=self.token(), json=body).status_code, 403)
        get.return_value.status_code = 200
        get.return_value.json.return_value = [{"householdId": "A"}]
        self.assertIn("Alertes : 1", self.client.post(CHAT, headers=self.token(),
            json=dict(question="Mes alertes ?", lang="fr")).json["answer"])

    def test_readiness_reports_ollama_failure(self):
        from app.services import readiness
        def fake_url(base, path):
            if path == "/actuator/health":
                return {"status": "UP"}
            return [] if path else {"keys": [{}]}
        with patch.object(readiness, "check_index", return_value=True), \
             patch.object(readiness, "check_url", side_effect=fake_url), \
             patch.object(readiness, "check_ollama", return_value=False):
            result = self.client.get("/health/ready")
            self.assertEqual(result.status_code, 503)
            self.assertEqual(result.json["components"]["ollama"], "DOWN")
            self.assertEqual(result.json["components"]["database"], "UP")

    def test_migrations(self):
        app = create_app(dict(TESTING=True, SQLALCHEMY_DATABASE_URI="sqlite://"))
        with app.app_context():
            upgrade()
            columns = {c["name"] for c in inspect(db.engine).get_columns("messages")}
            self.assertTrue({"lang", "sources", "chunks_retrieved"} <= columns)


class RegressionTests(unittest.TestCase):
    def test_periods_and_units(self):
        for text in ("Je produis 20 kWh par mois et je consomme 5 kWh par jour.",
                     "Et si je produis 12 kWh et je consomme 2 MWh ?"):
            self.assertEqual(surplus_answer(text, "fr", ["Je produis 17 kWh et consomme 9 kWh"]), CLARIFY["fr"])

    def test_grounding(self):
        doc = SimpleNamespace(page_content="Payments are simulated.", metadata={"source": "kb"})
        for model in [dict(quote=doc.page_content, answer="Tax 5 TND"), dict(passage=0),
                      dict(passage=True), dict(passage=1, answer="Tax 5 TND")]:
            self.assertEqual(supported_answer(json.dumps(model), [doc]), (None, []))

    @patch("app.services.marketplace.httpx.get")
    def test_filters(self, get):
        get.return_value.json.return_value = []
        for q, zone in [("Combien d’offres à Tunis ?", "Tunis"), ("Offres disponibles à Tunis aujourd’hui ?", "Tunis"),
                        ("Offres disponibles à moins de 1 TND ?", None), ("Offres disponibles à Tunis pour 5 kWh ?", "Tunis")]:
            self.assertEqual(listing_query(q), ("offers", zone))
        ask_question("Offres disponibles à Tunis pour 5 kWh à moins de 1 TND demain ?", "fr")
        params = get.call_args.kwargs["params"]
        self.assertEqual((params["zone"], params["minQuantityKwh"], params["maxPrice"]), ("Tunis", "5", "1"))
        self.assertLess(params["startTime"], params["endTime"])
        ask_question("Demandes ouvertes pour 5 kWh ?", "fr")
        self.assertEqual(get.call_args.kwargs["params"], {"minRemainingKwh": "5"})
