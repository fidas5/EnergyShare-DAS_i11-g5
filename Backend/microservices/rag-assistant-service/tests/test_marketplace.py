import unittest
from unittest.mock import patch

import httpx

from app.rag.chatbot import ask_question
from app.services.marketplace import MarketplaceUnavailable, listing_query


class MarketplaceTests(unittest.TestCase):
    def test_routing(self):
        self.assertEqual(listing_query("Quelles sont les offres à Tunis ?"), ("offers", "Tunis"))
        self.assertIsNone(listing_query("Comment publier une offre disponible ?"))
        self.assertIsNone(listing_query("Which service checks available surplus for the marketplace?"))
        self.assertEqual(listing_query("Show available offers in Sidi Bou Said"), ("offers", "Sidi Bou Said"))
        self.assertEqual(listing_query("ما هي الطلبات المفتوحة في تونس؟"), ("requests", "تونس"))

    @patch("app.services.marketplace.httpx.get")
    def test_listing(self, get):
        get.return_value.json.return_value = [
            dict(zone="Tunis", pricePerKwh=p, remainingKwh=7, sellerHouseholdId="secret")
            for p in [6, 5, 4, 3, 2, 1]
        ]
        result = ask_question("Offres disponibles à Tunis ?", "fr")
        self.assertEqual(get.call_args.kwargs["params"], {"zone": "Tunis"})
        self.assertEqual(result["sources"], ["Marketplace GET /api/offers/available"])
        self.assertIn("Prix 1 TND", result["answer"].splitlines()[1])
        self.assertNotIn("Prix 6 TND", result["answer"])
        self.assertNotIn("secret", str(result))
        self.assertEqual(result["chunks_retrieved"], 0)

    @patch("app.services.marketplace.httpx.get")
    def test_no_cache(self, get):
        get.return_value.json.side_effect = [
            [dict(zone="Sfax", requestedKwh=8.5, reservedKwh=2, maxPrice=0.5)], []
        ]
        for expected in ("6.5 kWh", "Demandes ouvertes : 0"):
            self.assertIn(expected, ask_question("Demandes ouvertes ?", "fr")["answer"])

    @patch("app.services.marketplace.httpx.get")
    def test_failure_is_not_empty(self, get):
        get.return_value.json.return_value = [{}]
        with self.assertRaises(MarketplaceUnavailable):
            ask_question("Available offers?")
        get.side_effect = httpx.ReadTimeout("offline")
        with self.assertRaises(MarketplaceUnavailable):
            ask_question("Available offers?")
