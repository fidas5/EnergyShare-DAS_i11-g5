"""Persist language and evidence and sort chats by their last activity."""
from alembic import op
import sqlalchemy as sa

revision = "2db6c86217ce"
down_revision = "60822bd5485c"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column("conversations", sa.Column("updated_at", sa.DateTime(), nullable=True))
    op.execute("UPDATE conversations SET updated_at = created_at WHERE updated_at IS NULL")
    op.add_column("messages", sa.Column("lang", sa.String(2)))
    op.add_column("messages", sa.Column("sources", sa.JSON()))
    op.add_column("messages", sa.Column("chunks_retrieved", sa.Integer()))


def downgrade():
    for field in ("chunks_retrieved", "sources", "lang"):
        op.drop_column("messages", field)
    op.drop_column("conversations", "updated_at")
