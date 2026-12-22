"""Text extraction for trusted, operator-provided knowledge files."""
import re
from zipfile import ZipFile
from html.parser import HTMLParser
from defusedxml import ElementTree


class TextHTML(HTMLParser):
    def __init__(self):
        super().__init__()
        self.parts = []

    def handle_data(self, data):
        self.parts.append(data)


def extract(path):
    ext = path.suffix.lower()
    if ext == ".pdf":
        from pypdf import PdfReader
        return "\n".join(page.extract_text() or "" for page in PdfReader(path).pages)
    if ext in {".html", ".htm"}:
        parser = TextHTML()
        parser.feed(path.read_text(encoding="utf-8-sig"))
        return " ".join(parser.parts)
    if ext not in {".docx", ".pptx", ".xlsx", ".odt", ".ods", ".odp", ".epub"}:
        return path.read_text(encoding="utf-8-sig")
    with ZipFile(path) as archive:
        if sum(i.file_size for i in archive.infolist()) > 64 * 1024 * 1024:
            raise ValueError("Document too large")
        def root(name):
            return ElementTree.fromstring(archive.read(name))
        if ext == ".xlsx":
            strings = []
            if "xl/sharedStrings.xml" in archive.namelist():
                strings = ["".join(s.itertext()) for s in root("xl/sharedStrings.xml")]
            rows = []
            for name in sorted(archive.namelist()):
                if not re.fullmatch(r"xl/worksheets/sheet\d+.xml", name):
                    continue
                for row in root(name).findall(".//{*}row"):
                    cells = []
                    for cell in row.findall("{*}c"):
                        value = cell.findtext("{*}v", "")
                        if cell.get("t") == "s":
                            value = strings[int(value)]
                        elif cell.get("t") == "inlineStr":
                            value = "".join(cell.itertext())
                        cells.append(value)
                    rows.append(" | ".join(cells))
            return "\n".join(rows)
        if ext == ".epub":
            parser = TextHTML()
            for name in sorted(archive.namelist()):
                if name.endswith((".xhtml", ".html", ".htm")):
                    parser.feed(archive.read(name).decode("utf-8-sig"))
            return " ".join(parser.parts)
        names = ["word/document.xml"] if ext == ".docx" else ["content.xml"]
        if ext == ".pptx":
            names = sorted((n for n in archive.namelist() if re.fullmatch(r"ppt/slides/slide\d+.xml", n)),
                           key=lambda n: int(re.search(r"\d+", n)[0]))
        return "\n".join("".join(p.itertext()) for name in names for p in root(name).iter()
                         if p.tag.split("}")[-1] in {"p", "h"})
