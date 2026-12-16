
FROM python:3.11-slim

WORKDIR /app

# Python settings
ENV PYTHONDONTWRITEBYTECODE=1
ENV PYTHONUNBUFFERED=1
ENV PIP_NO_CACHE_DIR=1

# CPU inference settings
ENV CUDA_VISIBLE_DEVICES=""
ENV TOKENIZERS_PARALLELISM=false

# Keep PyTorch on the CPU build when resolving sentence-transformers.
RUN python -m pip install --no-cache-dir \
    torch==2.6.0+cpu \
    --index-url https://download.pytorch.org/whl/cpu

# Install RAG dependencies
COPY requirements-docker.txt .

RUN python -m pip install --no-cache-dir \
    torch==2.6.0+cpu -r requirements-docker.txt \
    && python -m pip check

# Copy Flask application
COPY app/ ./app/
COPY knowledge_base/ ./knowledge_base/
COPY migrations/ ./migrations/
COPY run.py .

# Only the persistent directories need to be writable.
RUN useradd --create-home appuser \
    && install -d -o appuser -g appuser /app/chroma_db /app/.cache/huggingface

EXPOSE 5006

# Initialize the schema and refresh Chroma only when the documents change.
COPY --chmod=755 <<'SCRIPT' /usr/local/bin/start-rag
#!/bin/sh
set -eu
python -m flask --app run:app db upgrade
index_hash=$(find knowledge_base/energyshare -type f -exec sha256sum {} + | sort | sha256sum)
marker=/app/chroma_db/.energyshare-index
if [ ! -s /app/chroma_db/chroma.sqlite3 ] || [ "$index_hash" != "$(cat "$marker" 2>/dev/null || true)" ]; then
    python -m app.rag.load_data
    echo "$index_hash" > "$marker"
fi
exec python run.py
SCRIPT

# Normalize Windows checkouts before Linux reads the shebang.
RUN sed -i 's/\r$//' /usr/local/bin/start-rag && sh -n /usr/local/bin/start-rag

USER appuser
CMD ["start-rag"]
