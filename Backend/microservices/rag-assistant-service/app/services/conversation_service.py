
from app.extensions import db
from app.models import Conversation, Message


# -----------------------------
# CREATE
# -----------------------------

def create_conversation(owner_user_id, title="New conversation"):
    conversation = Conversation(
        owner_user_id=owner_user_id,
        title=title.strip()[:255],
    )

    db.session.add(conversation)
    db.session.flush()

    return conversation


# -----------------------------
# READ
# -----------------------------

def owner_filter(owner_user_id):
    column = Conversation.owner_user_id
    match = column == owner_user_id
    # Keep the indexed lookup, then enforce exact identity on MySQL's
    # case- and accent-insensitive default collation.
    if db.session.get_bind().dialect.name == "mysql":
        return match & (db.cast(column, db.LargeBinary) == owner_user_id.encode("utf-8"))
    return match


def get_conversation(conversation_id, owner_user_id, *, lock=False):
    statement = db.select(Conversation).where(
        Conversation.id == conversation_id,
        owner_filter(owner_user_id),
    )
    if lock:
        statement = statement.with_for_update()
    return db.session.execute(statement).scalar_one_or_none()


def list_conversations(owner_user_id, page=1, limit=10):
    statement = (
        db.select(Conversation)
        .where(owner_filter(owner_user_id))
        .order_by(Conversation.updated_at.desc(),
                  Conversation.id.desc())
    )

    return db.paginate(
        statement,
        page=page,
        per_page=limit,
        max_per_page=50,
        error_out=False,
    )


def get_history(conversation_id, limit=10):
    """Load latest messages in chronological order."""

    statement = db.select(Message).where(Message.conversation_id == conversation_id)
    messages = db.session.execute(
        statement.order_by(Message.id.desc()).limit(limit)
    ).scalars().all()

    return list(reversed(messages))


def list_messages(conversation_id, page=1, limit=20):
    statement = (
        db.select(Message)
        .where(Message.conversation_id == conversation_id)
        .order_by(Message.id.asc())
    )

    return db.paginate(
        statement,
        page=page,
        per_page=limit,
        max_per_page=100,
        error_out=False,
    )


def format_history(messages):
    lines = []

    for message in messages:
        # Keep private readings and live inventory out of subsequent model prompts.
        if any(source.startswith(("Monitoring GET ", "Marketplace GET ")) for source in message.sources or []):
            continue
        role = "User" if message.role == "user" else "Assistant"
        lines.append(f"{role}: {message.content}")

    return "\n\n".join(lines)


# -----------------------------
# UPDATE
# -----------------------------

def rename_conversation(conversation, title):
    conversation.title = title.strip()
    conversation.touch()
    return conversation


# -----------------------------
# DELETE
# -----------------------------

def delete_conversation(conversation):
    db.session.delete(conversation)


# -----------------------------
# MESSAGES
# -----------------------------

def save_message(conversation_id, role, content):
    if role not in {"user", "assistant"}:
        raise ValueError("Invalid message role")

    message = Message(
        conversation_id=conversation_id,
        role=role,
        content=content,
    )

    db.session.add(message)
    return message


def get_message(conversation_id, message_id):
    return db.session.execute(db.select(Message).where(
        Message.conversation_id == conversation_id,
        Message.id == message_id,
    )).scalar_one_or_none()


def get_reply(question):
    # IDs can be interleaved across conversations. Never assume id + 1.
    following = db.session.execute(
        db.select(Message)
        .where(Message.conversation_id == question.conversation_id,
               Message.id > question.id)
        .order_by(Message.id).limit(1)
    ).scalar_one_or_none()
    return following if following and following.role == "assistant" else None


# -----------------------------
# SERIALIZATION
# -----------------------------

def serialize_conversation(conversation):
    return {
        "id": conversation.id,
        "title": conversation.title,
        "updated_at": (conversation.updated_at or conversation.created_at).isoformat(),
        "created_at": conversation.created_at.isoformat(),
    }


def serialize_message(message):
    return {
        "id": message.id,
        "conversation_id": message.conversation_id,
        "role": message.role,
        "content": message.content,
        "lang": message.lang,
        "sources": message.sources or [],
        "chunks_retrieved": message.chunks_retrieved,
        "created_at": message.created_at.isoformat(),
    }


def serialize_pagination(pagination):
    return {
        "page": pagination.page,
        "limit": pagination.per_page,
        "total": pagination.total,
        "total_pages": pagination.pages,
        "has_next": pagination.has_next,
        "has_prev": pagination.has_prev,
    }
