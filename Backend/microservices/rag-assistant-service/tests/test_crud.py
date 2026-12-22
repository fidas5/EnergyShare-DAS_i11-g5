import os
import unittest
from unittest.mock import patch
from uuid import uuid4

from flask import g
from flask_migrate import upgrade
from sqlalchemy import BigInteger
from sqlalchemy.ext.compiler import compiles

from app import create_app
from app.extensions import db
from app.models import Message
from app.services.conversation_service import save_message

BASE = "/api/ai/conversations"
CHAT = "/api/ai/chat"


@compiles(BigInteger, "sqlite")
def sqlite_integer(element, compiler, **kw):
    # SQLite only auto-increments a primary key declared exactly INTEGER.
    return "INTEGER"


def generate(query, **kwargs):
    return dict(answer="Réponse " + query, sources=[], chunks_retrieved=0)


class CrudTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        port = os.getenv("RAG_TEST_MYSQL_PORT")
        uri = "sqlite://"
        if port:
            uri = (f"mysql+pymysql://rag_test:{os.environ['RAG_TEST_PASSWORD']}"
                   f"@127.0.0.1:{int(port)}/rag_crud_test?charset=utf8mb4")
        cls.app = create_app(dict(TESTING=True, SQLALCHEMY_DATABASE_URI=uri))
        with cls.app.app_context():
            if port:
                upgrade()
            else:
                db.create_all()

    def setUp(self):
        self.owner = "User-" + uuid4().hex
        def identity():
            g.owner = self.owner
        self.enterContext(patch.dict(self.app.before_request_funcs, {None: [identity]}))
        self.model = self.enterContext(patch("app.routes.chat_routes.ask_question", side_effect=generate))
        self.client = self.app.test_client()

    def create(self):
        response = self.client.post(BASE, json={"title": " Test "})
        self.assertEqual(response.status_code, 201)
        self.assertEqual(response.json["conversation"]["title"], "Test")
        return BASE + "/" + str(response.json["conversation"]["id"])

    def send(self, url, question="Bonjour"):
        result = self.client.post(url + "/messages", json=dict(question=question, lang="fr"))
        self.assertEqual(result.status_code, 201)
        return url + "/messages/" + str(result.json["user_message_id"])

    def test_conversation_crud_and_cascade(self):
        url = self.create()
        self.send(url)
        ids = [m["id"] for m in self.client.get(url).json["messages"]]
        self.assertEqual(len(ids), 2)
        self.assertEqual(self.client.patch(url, json=dict(title=" Énergie ")).status_code, 200)
        self.create()
        page = self.client.get(BASE + "?page=2&limit=1").json
        self.assertEqual(page["pagination"]["total"], 2)
        self.assertEqual(page["conversations"][0]["title"], "Énergie")
        self.assertEqual(self.client.delete(url).status_code, 200)
        self.assertEqual(self.client.get(url).status_code, 404)
        with self.app.app_context():
            for mid in ids:
                self.assertIsNone(db.session.get(Message, mid))

    def test_chat_compatibility_and_pagination(self):
        response = self.client.post(CHAT, json=dict(question="Prix ?"))
        self.assertEqual(response.status_code, 200)
        cid = response.json["conversation_id"]
        url = f"{BASE}/{cid}/messages"
        self.assertEqual(self.client.post(CHAT, json=dict(question="Et demain ?", conversation_id=cid)).status_code, 200)
        page = self.client.get(url + "?page=2&limit=1").json
        self.assertEqual(page["pagination"]["total"], 4)
        self.assertEqual(page["messages"][0]["id"], response.json["assistant_message_id"])
        self.assertEqual(page["conversation"]["title"], "Prix ?")

    def test_edit_regenerates_only_last_exchange(self):
        url = self.create()
        first = self.send(url, "A")
        last = self.send(url, "B")
        before = self.client.get(url).json["messages"]
        reply = url + "/messages/" + str(before[-1]["id"])
        for target in (first, reply):
            self.assertEqual(self.client.patch(target, json=dict(question="C")).status_code, 409)
        self.assertEqual(self.client.delete(reply).status_code, 409)
        result = self.client.patch(last, json=dict(question="C", lang="fr"))
        self.assertEqual(result.status_code, 200)
        self.assertEqual(self.model.call_args.kwargs["chat_history"], "User: A\n\nAssistant: Réponse A")
        self.assertEqual(self.client.get(last).json["message"]["content"], "C")
        self.assertEqual(self.client.get(reply).json["message"]["content"], "Réponse C")
        self.assertEqual(self.client.delete(first).status_code, 204)
        self.assertEqual(self.client.get(first).status_code, 404)
        self.assertEqual([m["id"] for m in self.client.get(url).json["messages"]],
                         [m["id"] for m in before[-2:]])

    def test_access_control(self):
        url = self.create()
        question = self.send(url)
        other = self.create()
        self.assertEqual(self.client.delete(question.replace(url + "/", other + "/")).status_code, 404)
        self.owner = self.owner.lower()
        self.assertEqual(self.client.get(BASE).json["conversations"], [])
        for target in (url, question):
            self.assertEqual(self.client.get(target).status_code, 404)
            self.assertEqual(self.client.patch(target, json=dict(question="X", title="X")).status_code, 404)
            self.assertEqual(self.client.delete(target).status_code, 404)
        self.assertEqual(self.client.post(url + "/messages", json=dict(question="X")).status_code, 404)
        self.model.assert_called_once()

    def test_invalid_payloads(self):
        for body in ("null", "{", "[]"):
            self.assertEqual(self.client.post(BASE, data=body, content_type="application/json").status_code, 400)
        for title in (" ", "a" * 256):
            self.assertEqual(self.client.post(BASE, json=dict(title=title)).status_code, 400)
        self.assertEqual(self.client.get(BASE + "?page=0").status_code, 400)
        url = self.create() + "/messages"
        self.assertEqual(self.client.get(url + "?limit=101").status_code, 400)
        for fields in [dict(question=" "), dict(question="q"*4001), dict(lang=[]),
                       dict(role="assistant"), dict(owner_user_id="x"), dict(conversation_id=True),
                       dict(conversation_id=999999)]:
            self.assertEqual(self.client.post(url, json={"question": "Q", **fields}).status_code, 400)
        self.model.assert_not_called()

    def test_generation_failure_preserves_history(self):
        url = self.create()
        question = self.send(url)
        before = self.client.get(url).json
        self.model.side_effect = RuntimeError("offline")
        with self.assertLogs(self.app.logger, level="ERROR"):
            self.assertEqual(self.client.patch(question, json=dict(question="X")).status_code, 503)
            self.assertEqual(self.client.post(CHAT, json=dict(question="X")).status_code, 503)
        self.assertEqual(self.client.get(url).json, before)
        self.assertEqual(self.client.get(BASE).json["pagination"]["total"], 1)

    def test_ollama_disconnect_does_not_duplicate_messages(self):
        from unittest.mock import Mock
        from ollama import ResponseError
        from app.rag.chatbot import generate as invoke_with_retry

        chain = Mock()
        chain.invoke.side_effect = [ResponseError("stream interrupted"), generate("Q")]
        self.model.side_effect = lambda **kw: invoke_with_retry(chain, kw)
        url = self.create()
        self.send(url, "Q")
        self.assertEqual(chain.invoke.call_count, 2)
        self.assertEqual([m["content"] for m in self.client.get(url).json["messages"]],
                         ["Q", "Réponse Q"])

    def test_concurrent_append(self):
        url = self.create()
        cid = int(url.split("/")[-1])

        def concurrent_write(**kwargs):
            with self.app.app_context():
                save_message(cid, "user", "Another question")
                save_message(cid, "assistant", "Another answer")
                db.session.commit()
            return generate(**kwargs)

        self.model.side_effect = concurrent_write
        result = self.client.post(url + "/messages", json=dict(question="Stale"))
        self.assertEqual(result.status_code, 409)
        self.assertEqual([m["content"] for m in self.client.get(url).json["messages"]],
                         ["Another question", "Another answer"])
