from time import monotonic

from flask import Blueprint, current_app, jsonify, request

from app.extensions import db
from app.services.auth_context import get_owner
from app.services.marketplace import MarketplaceUnavailable
from app.services.monitoring import MonitoringError
from app.services.conversation_service import (
    create_conversation, format_history, get_conversation, get_history,
    get_message, get_reply, save_message, serialize_message,
)


chat_bp = Blueprint("chat", __name__, url_prefix="/api/ai")
MESSAGES = "/conversations/<int:conversation_id>/messages"
MESSAGE = MESSAGES + "/<int:message_id>"


def ask_question(**kwargs):
    # Keep CRUD and migrations independent of model loading.
    from app.rag.chatbot import ask_question as generate
    return generate(**kwargs)


def error(message, status):
    return jsonify(error=message), status


@chat_bp.get(MESSAGE)
@chat_bp.delete(MESSAGE)
def message_detail(conversation_id, message_id):
    owner = get_owner()
    deleting = request.method == "DELETE"
    try:
        conversation = get_conversation(conversation_id, owner, lock=deleting)
        if conversation is None:
            return error("Conversation not found", 404)
        message = get_message(conversation_id, message_id)
        if message is None:
            return error("Message not found", 404)
        if not deleting:
            return jsonify(message=serialize_message(message))
        if message.role != "user":
            return error("Delete the user question to remove the exchange", 409)
        reply = get_reply(message)
        if reply is None:
            return error("Incomplete exchange", 409)
        conversation.touch()
        db.session.delete(reply)
        db.session.delete(message)
        db.session.commit()
        return "", 204
    except Exception:
        db.session.rollback()
        current_app.logger.exception("Message operation failed")
        return error("Message operation failed", 500)


@chat_bp.post("/chat")
@chat_bp.post(MESSAGES)
@chat_bp.patch(MESSAGE)
def chat(conversation_id=None, message_id=None):
    started = monotonic()
    owner = get_owner()
    data = request.get_json(silent=True)
    if not isinstance(data, dict):
        return error("JSON object required", 400)
    if "role" in data or "owner_user_id" in data:
        return error("Role and owner are assigned by the server", 400)
    nested = conversation_id is not None
    if "conversation_id" in data:
        supplied = data["conversation_id"]
        if supplied is not None and (type(supplied) is not int or supplied <= 0):
            return error("Invalid conversation_id", 400)
        if nested and supplied != conversation_id:
            return error("Conflicting conversation_id", 400)
        conversation_id = supplied

    question = data.get("question")
    lang = data.get("lang", "en")
    if not isinstance(question, str) or not question.strip():
        return error("Question is required", 400)
    question = question.strip()
    if len(question) > 4000:
        return error("Question is too long", 400)
    if not isinstance(lang, str) or lang not in {"en", "fr", "ar"}:
        return error("Unsupported language", 400)

    editing = message_id is not None
    history_text = ""
    previous_questions = []
    try:
        if conversation_id is not None:
            if get_conversation(conversation_id, owner) is None:
                return error("Conversation not found", 404)
            if editing and get_message(conversation_id, message_id) is None:
                return error("Message not found", 404)
            # Keep ten preceding messages, excluding the exchange being corrected.
            limit = 12 if editing else 10
            history = get_history(conversation_id, limit)
            if editing and (len(history) < 2 or history[-2].id != message_id
                            or history[-2].role != "user" or history[-1].role != "assistant"):
                return error("Only the last user question can be edited", 409)
            snapshot = [(m.id, m.role, m.content) for m in history]
            preceding = history[:-2] if editing else history
            history_text = format_history(preceding)
            previous_questions = [m.content for m in preceding if m.role == "user"]
            # Release the database connection while the model generates the answer.
            db.session.rollback()

        result = ask_question(query=question, lang=lang, project="energyshare",
                              chat_history=history_text, previous_questions=previous_questions)
        if monotonic() - started > 100:
            raise TimeoutError("Gateway deadline approaching")
        answer = result["answer"]
        if not isinstance(answer, str) or not answer.strip():
            raise ValueError("Empty assistant response")

        if conversation_id is None:
            conversation = create_conversation(owner, question[:100])
            conversation_id = conversation.id
        else:
            conversation = get_conversation(conversation_id, owner, lock=True)
            if conversation is None:
                return error("Conversation not found", 404)
            current = get_history(conversation_id, limit)
            if snapshot != [(m.id, m.role, m.content) for m in current]:
                return error("Conversation changed. Refresh and retry.", 409)

        if editing:
            user_message, assistant_message = current[-2:]
            if len(current) == 2 and conversation.title == user_message.content[:100].strip():
                conversation.title = question[:100].strip()
            user_message.content = question
            assistant_message.content = answer
        else:
            user_message = save_message(conversation_id, "user", question)
            assistant_message = save_message(conversation_id, "assistant", answer)

        conversation.touch()
        user_message.lang = assistant_message.lang = lang
        assistant_message.sources = result["sources"]
        assistant_message.chunks_retrieved = result["chunks_retrieved"]
        db.session.flush()
        response = jsonify(
            conversation_id=conversation_id,
            question=question,
            answer=answer,
            sources=result["sources"],
            chunks_retrieved=result["chunks_retrieved"],
            user_message_id=user_message.id,
            assistant_message_id=assistant_message.id,
        )
        db.session.commit()
        return response, 201 if nested and not editing else 200
    except TimeoutError:
        db.session.rollback()
        return error("Assistant busy. Retry later.", 503)
    except MonitoringError as exc:
        db.session.rollback()
        return error(str(exc), exc.status)
    except MarketplaceUnavailable:
        db.session.rollback()
        current_app.logger.warning("Marketplace unavailable")
        return error("Marketplace unavailable. Please retry later.", 503)
    except Exception:
        db.session.rollback()
        current_app.logger.exception("Chat request failed")
        return error("Failed to generate or save response", 503)
