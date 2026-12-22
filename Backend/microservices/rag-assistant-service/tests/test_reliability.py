import json
import unittest
from types import SimpleNamespace
from unittest.mock import Mock, patch
from ollama import ResponseError

from app.rag.chatbot import UNKNOWN, ask_question, generate, supported_answer
from app.rag.surplus import CLARIFY, surplus_answer


class ReliabilityTests(unittest.TestCase):
    def test_cuda_failure_falls_back_once(self):
        gpu, cpu = Mock(), Mock()
        gpu.invoke.side_effect = ResponseError("CUDA error", 500)
        cpu.return_value.invoke.return_value = '{"passage":1}'
        self.assertEqual(generate(gpu, {"question": "Q"}, cpu), '{"passage":1}')
        cpu.return_value.invoke.assert_called_once_with({"question": "Q"})
        gpu.invoke.side_effect = ResponseError("Model missing", 404)
        with self.assertRaises(ResponseError):
            generate(gpu, {}, cpu)
        cpu.assert_called_once()

    def test_balances(self):
        for produced, consumed, surplus, deficit in [
            ("17", "9", "8", "0"), ("17", "20", "0", "3"),
            ("10", "10", "0", "0"), ("1,3", "1.2", "0.1", "0"),
        ]:
            with self.subTest(produced=produced, consumed=consumed):
                text = f"Je produis {produced} kWh et je consomme {consumed} kWh."
                self.assertEqual(surplus_answer(text, "fr"),
                                 f"Surplus disponible : {surplus} kWh. Déficit : {deficit} kWh.")

    def test_languages(self):
        self.assertEqual(surplus_answer("I consume 9 kWh and produce 12 kWh", "en"),
                         "Available surplus: 3 kWh. Deficit: 0 kWh.")
        self.assertEqual(surplus_answer("أنتج ١٧ كيلوواط ساعة و أستهلك ٢٠ كيلوواط ساعة", "ar"),
                         "الفائض المتاح: 0 كيلوواط ساعة. العجز: 3 كيلوواط ساعة.")

    def test_ambiguous_readings(self):
        for query in ("Je consomme 9 kWh", "Production -1 kWh consommation 2 kWh",
                      "Quel surplus pour 3 kWh et 6 kWh ?", "Je produis 2 kWh et je produis 7 kWh"):
            self.assertEqual(surplus_answer(query, "fr"), CLARIFY["fr"])
        self.assertIsNone(surplus_answer("Comment calcule-t-on le surplus ?", "fr"))

    def test_history(self):
        past = ["Mon foyer produit 17 kWh et consomme 9 kWh."]
        query = "Et si ma consommation passe à 20 kWh ?"
        self.assertEqual(surplus_answer(query, "fr", past),
                         "Surplus disponible : 0 kWh. Déficit : 3 kWh.")
        self.assertEqual(surplus_answer(query, "fr", past + ["Autre sujet"]), CLARIFY["fr"])

    def test_citation(self):
        passage = "Transactions and payments are simulated."
        doc = SimpleNamespace(page_content=passage, metadata={"source": "marketplace"})
        for raw in ("invalid", "{}", "[]", '{"quote":"fake","answer":"yes"}',
                    json.dumps(dict(quote=passage, answer="Call 12345678"))):
            self.assertEqual(supported_answer(raw, [doc]), (None, []))
        doc.page_content += "\nLes paiements sont simulés."
        doc.metadata["fr"] = "Les paiements sont simulés."
        raw = json.dumps(dict(passage=1))
        self.assertEqual(supported_answer(raw, [doc], "fr"), ("Les paiements sont simulés.", ["marketplace"]))

    @patch("app.rag.chatbot.load_models")
    def test_missing_evidence(self, load):
        retrieve = load.return_value.as_retriever.return_value.invoke
        for docs in ([], [SimpleNamespace(page_content="EnergyShare")]):
            retrieve.return_value = docs
            result = ask_question("Quel est le numéro de téléphone du support ?", "fr")
            self.assertEqual(result["answer"], UNKNOWN["fr"])
            self.assertEqual(result["sources"], [])
