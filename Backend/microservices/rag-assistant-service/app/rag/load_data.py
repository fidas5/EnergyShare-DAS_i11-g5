"""Build a new Chroma collection and publish it only after verification."""
import hashlib
import json
import re
from uuid import uuid4

from filelock import FileLock
from chromadb.errors import NotFoundError
from langchain_core.documents import Document

from app.rag.documents import extract
from app.rag.vector_store import (
    CHROMA_DB_DIR, EMBEDDING_MODEL, KNOWLEDGE_BASE_DIR, COLLECTION_NAME,
    open_collection, read_manifest,
)

SUPPORTED_EXTENSIONS = set(".txt .md .rst .csv .json .jsonl .xml .html .htm .pdf .docx .pptx .xlsx .odt .ods .odp .epub".split())
EXCLUDED_DIRS = {".git", ".venv", "venv", "__pycache__", "node_modules", "dist", "build"}


def ingest_energyshare(project_name="energyshare", chunk_size=500, chunk_overlap=50, *, refresh=False):
    if not re.fullmatch(r"[\w-]+", project_name) or not 0 <= chunk_overlap < chunk_size:
        raise ValueError("Invalid project or chunk size")
    folder = KNOWLEDGE_BASE_DIR / project_name
    CHROMA_DB_DIR.mkdir(parents=True, exist_ok=True)
    target = CHROMA_DB_DIR / f"{project_name}.json"
    with FileLock(str(target) + ".lock", timeout=180):
        documents = []
        aligned = []
        files = 0
        digest = hashlib.sha256(f"v2:{EMBEDDING_MODEL}:{chunk_size}:{chunk_overlap}".encode())
        for path in sorted(folder.rglob("*")):
            if not path.is_file() or path.suffix.lower() not in SUPPORTED_EXTENSIONS:
                continue
            if EXCLUDED_DIRS.intersection(path.relative_to(folder).parts):
                continue
            source = path.relative_to(KNOWLEDGE_BASE_DIR).as_posix()
            content = extract(path).strip()
            if not content:
                raise ValueError(f"No extractable text in {source}")
            digest.update(json.dumps([source, content]).encode())
            files += 1
            metadata = {
                "project": project_name, "source": source, "category": path.stem,
                "file_type": path.suffix.lower(), "embedding_model": EMBEDDING_MODEL,
            }
            if content.startswith("<!-- en fr ar -->"):
                for paragraph in content.split("\n", 1)[1].strip().split("\n\n"):
                    lines = paragraph.splitlines()
                    if len(lines) != 3 or not all(line.strip() for line in lines):
                        raise ValueError(f"Expected three translations in {source}")
                    translations = dict(zip(("en", "fr", "ar"), lines))
                    aligned.append(Document(page_content=paragraph, metadata={**metadata, **translations}))
            else:
                documents.append(Document(page_content=content, metadata=metadata))
        if not documents and not aligned:
            raise ValueError("No valid documents found")
        current = read_manifest(project_name)
        if not refresh and current.get("digest") == digest.hexdigest():
            try:
                active = open_collection(current["collection"], False)
            except (ValueError, KeyError, NotFoundError):
                active = None
            if active is not None and active._collection.count() == current["chunks_added"]:
                return current
        chunks = []
        if documents:
            from langchain_text_splitters import RecursiveCharacterTextSplitter
            splitter = RecursiveCharacterTextSplitter(
                chunk_size=chunk_size, chunk_overlap=chunk_overlap,
                separators=["\n\n", "\n", ". ", " ", ""],
            )
            chunks = splitter.split_documents(documents)
        chunks.extend(aligned)
        if not chunks:
            raise ValueError("No chunks")
        name = COLLECTION_NAME + "_" + uuid4().hex
        db = open_collection(name, True)
        temp = target.with_suffix(".tmp")
        try:
            for i, doc in enumerate(chunks):
                doc.metadata["chunk_index"] = i
            for i in range(0, len(chunks), 64):
                batch = chunks[i:i + 64]
                db.add_documents(batch, ids=[str(d.metadata["chunk_index"]) for d in batch])
            count = db._collection.count()
            if count != len(chunks):
                raise RuntimeError("Incomplete Chroma index")
            result = dict(status="success", project=project_name, collection=name, digest=digest.hexdigest(),
                          documents_loaded=files, chunks_added=count, total_chunks=count)
            temp.write_text(json.dumps(result), encoding="utf-8")
            temp.replace(target)
        except Exception:
            temp.unlink(missing_ok=True)
            db.delete_collection()
            raise
        return result


if __name__ == "__main__":
    import sys
    print(json.dumps(ingest_energyshare(refresh="--force" in sys.argv), indent=2))
