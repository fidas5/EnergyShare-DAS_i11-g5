import json
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch
from zipfile import ZipFile

from app.rag.documents import extract
from app.rag.chatbot import prompt_inputs, supported_answer


class DocumentTests(unittest.TestCase):
    def test_office(self):
        with tempfile.TemporaryDirectory() as folder:
            for suffix, member in [("docx", "word/document.xml"), ("pptx", "ppt/slides/slide1.xml"),
                                   ("odt", "content.xml"), ("xlsx", "xl/worksheets/sheet1.xml")]:
                path = Path(folder) / ("example." + suffix)
                with ZipFile(path, "w") as archive:
                    archive.writestr(member, "<root><p><t>solar</t></p><row><c><v>solar</v></c></row></root>")
                self.assertEqual(extract(path), "solar")

    def test_prompt_budget_and_localized_passage(self):
        docs = [SimpleNamespace(metadata={"source": "test", "fr": "Bonjour"}, page_content="Hello\nBonjour")]
        inputs, visible = prompt_inputs(docs, "Question", "fr", "أ" * 3000)
        self.assertLessEqual(len(inputs["chat_history"].encode()), 1200)
        self.assertEqual(supported_answer('{"passage":1}', visible, "fr"), ("Bonjour", ["test"]))
        self.assertFalse(prompt_inputs(docs, "أ" * 4000, "ar", "")[1])

    def test_staging_failure_leaves_previous_manifest(self):
        from app.rag import load_data
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "energyshare").mkdir()
            doc = root / "energyshare" / "sample.md"
            doc.write_text("<!-- en fr ar -->\nEnergy\nEnergie\nEnergy")
            manifest = root / "energyshare.json"
            manifest.write_text(json.dumps({"collection": "previous"}))
            staging = Mock()
            staging.add_documents.side_effect = RuntimeError("write failed")
            with patch.object(load_data, "CHROMA_DB_DIR", root), \
                 patch.object(load_data, "KNOWLEDGE_BASE_DIR", root), \
                 patch.object(load_data, "open_collection", return_value=staging):
                with self.assertRaises(RuntimeError):
                    load_data.ingest_energyshare()
                self.assertEqual(json.loads(manifest.read_text())["collection"], "previous")
                staging.delete_collection.assert_called_once()
                doc.write_text("")
                with self.assertRaises(ValueError):
                    load_data.ingest_energyshare()
                self.assertEqual(json.loads(manifest.read_text())["collection"], "previous")
