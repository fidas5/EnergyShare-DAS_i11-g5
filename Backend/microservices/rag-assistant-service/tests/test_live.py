"""Opt-in read-only probes. No chat messages are inserted."""
import os
import unittest
from uuid import uuid4

from app import create_app
from app.services.conversation_service import list_conversations
from app.services.readiness import check_database, check_ollama, check_url
from app.services.auth_context import key_client
from app.services.marketplace import marketplace_answer


@unittest.skipUnless(os.getenv("RAG_LIVE") == "1", "Set RAG_LIVE=1 to check local services")
class LiveServices(unittest.TestCase):
    def test_mysql(self):
        with create_app().app_context():
            self.assertTrue(check_database())
            self.assertEqual(list_conversations(str(uuid4()), 1, 1).total, 0)

    def test_marketplace(self):
        token = os.getenv("RAG_LIVE_TOKEN", "").strip()
        if not token:
            self.fail("Set RAG_LIVE_TOKEN to a current Keycloak access token (USER or ADMIN).")
        app = create_app()
        # Run the same authentication hook as the chat route without saving any messages.
        with app.test_request_context("/api/ai/chat", method="POST",
                                      headers={"Authorization": f"Bearer {token}"}):
            if app.preprocess_request() is not None:
                self.fail("RAG authentication failed. Check RAG_LIVE_TOKEN and Keycloak.")
            for query in ["Offres disponibles à Tunis ?", "Demandes ouvertes ?"]:
                answer, source = marketplace_answer(query, "fr")
                self.assertTrue(answer)
                self.assertTrue(source.startswith("Marketplace GET"))

    def test_monitoring(self):
        base = os.getenv("MONITORING_BASE_URL", "http://127.0.0.1:8082")
        self.assertEqual(check_url(base, "/actuator/health")["status"], "UP")

    def test_keycloak(self):
        issuer = os.getenv("KEYCLOAK_ISSUER", "http://localhost:8180/realms/energyshare")
        uri = os.getenv("KEYCLOAK_JWK_SET_URI", issuer + "/protocol/openid-connect/certs")
        self.assertTrue(key_client(uri).get_signing_keys())

    def test_ollama_model(self):
        self.assertTrue(check_ollama())


@unittest.skipUnless(os.getenv("RAG_INFERENCE") == "1", "Requires a loaded embedding index and Ollama")
class LiveInference(unittest.TestCase):
    def test_answers(self):
        from app.rag.chatbot import ask_question
        for lang, question, expected in [
            ("fr", "Quelles informations faut-il fournir pour publier une offre ?", "prix"),
            ("en", "Which service checks available surplus for the marketplace and how?", "OpenFeign"),
            ("ar", "هل يتم تحويل أموال حقيقية أو نقل الكهرباء فعليا في منصة EnergyShare؟", "الكهرباء"),
        ]:
            with self.subTest(lang=lang):
                reply = ask_question(question, lang)
                self.assertIn(expected, reply["answer"])
                self.assertTrue(reply["sources"])
