#!/usr/bin/env python3
"""Unit-style verification table for DownloadFilenameResolver.ensureNonBinExtension / resolveFileName."""

from __future__ import annotations

import pathlib
import re
import time
import urllib.parse

RESOLVER_PATH = (
    pathlib.Path(__file__).resolve().parents[1]
    / "app/src/main/java/com/evo/evorez/downloads/DownloadFilenameResolver.kt"
)

GENERIC_STEMS = {"download", "downloadfile", "file", "index", "get", "attachment"}
SERVER_SCRIPT_EXTENSIONS = {
    "php", "asp", "aspx", "jsp", "jspx", "cgi", "pl", "py", "do", "action", "cfm", "html", "htm"
}

MIME_TO_EXT = {
    "application/vnd.android.package-archive": "apk",
    "application/x-bittorrent": "torrent",
    "application/pdf": "pdf",
    "application/zip": "zip",
    "application/x-zip-compressed": "zip",
    "application/x-rar-compressed": "rar",
    "application/vnd.rar": "rar",
    "application/x-7z-compressed": "7z",
    "application/gzip": "gz",
    "application/x-gzip": "gz",
    "image/webp": "webp",
    "image/png": "png",
    "image/jpeg": "jpg",
    "video/mp4": "mp4",
    "video/x-matroska": "mkv",
    "audio/mpeg": "mp3",
    "text/html": "html",
}


def verify_kotlin_constants() -> None:
    text = RESOLVER_PATH.read_text(encoding="utf-8")
    m = re.search(r"SERVER_SCRIPT_EXTENSIONS\s*=\s*setOf\((.*?)\)", text, re.S)
    assert m, "SERVER_SCRIPT_EXTENSIONS not found in DownloadFilenameResolver.kt"
    kotlin_set = set(re.findall(r'"([a-z0-9]+)"', m.group(1)))
    assert kotlin_set == SERVER_SCRIPT_EXTENSIONS, (
        f"Mismatch between Kotlin {kotlin_set} and Python {SERVER_SCRIPT_EXTENSIONS}"
    )
    assert "fromContentDisposition: Boolean = false" in text


def sanitize_raw_candidate(raw: str | None) -> str | None:
    if not raw or not raw.strip():
        return None
    s = raw.replace("\\", "/").rsplit("/", 1)[-1].strip()
    out = []
    for ch in s:
        code = ord(ch)
        if code < 0x20 or code == 0x7F:
            continue
        out.append("_" if ch in '\\/:*?"<>|' else ch)
    s = "".join(out).strip()
    while ".." in s:
        s = s.replace("..", ".")
    s = s.lstrip(".").strip()
    if not s or s in {".", ".."}:
        return None
    return s


def extract_valid_extension(file_name: str) -> str | None:
    dot_idx = file_name.rfind(".")
    if dot_idx <= 0 or dot_idx >= len(file_name) - 1:
        return None
    ext = file_name[dot_idx + 1 :]
    return ext if re.match(r"^[A-Za-z0-9]{1,12}$", ext) else None


def sanitize_file_name(raw: str, ts: int = 1700000000000) -> str:
    candidate = sanitize_raw_candidate(raw) or f"download_{ts}"
    if len(candidate) <= 120:
        return candidate
    ext = extract_valid_extension(candidate)
    if ext is not None and len(ext) + 2 < 120:
        stem_max = 120 - len(ext) - 1
        stem = candidate[: candidate.rfind(".")][:stem_max].rstrip(".")
        return f"{stem}.{ext}"
    return candidate[:120]


def normalize_mime(url: str, mime_type: str | None) -> str:
    cleaned = (mime_type or "").split(";", 1)[0].strip().lower()
    if cleaned and cleaned not in {"application/unknown", "*/*"}:
        return cleaned
    return "application/octet-stream"


def parse_content_disposition(disposition: str | None) -> str | None:
    if not disposition or not disposition.strip():
        return None
    m_ext = re.search(r'filename\*\s*=\s*"?([^\'";]+)\'([^\'";]*)\'([^";]+)"?', disposition, re.I)
    if m_ext:
        cs = m_ext.group(1).strip() or "utf-8"
        decoded = urllib.parse.unquote(m_ext.group(3).strip(), encoding=cs, errors="replace")
        clean = sanitize_raw_candidate(decoded)
        if clean:
            return clean
    m_q = re.search(r'filename\s*=\s*"([^"]+)"', disposition, re.I)
    if m_q:
        clean = sanitize_raw_candidate(m_q.group(1))
        if clean:
            return clean
    m_u = re.search(r"filename\s*=\s*([^;]+)", disposition, re.I)
    if m_u:
        clean = sanitize_raw_candidate(m_u.group(1).strip().strip('"'))
        if clean:
            return clean
    return None


def extract_url_path_name(url: str) -> str | None:
    path = urllib.parse.urlparse(url).path
    segments = [seg for seg in path.split("/") if seg]
    if not segments:
        return None
    last = urllib.parse.unquote(segments[-1])
    clean = sanitize_raw_candidate(last)
    if not clean:
        return None
    stem = clean.rsplit(".", 1)[0].lower() if "." in clean else clean.lower()
    ext = clean.rsplit(".", 1)[1] if "." in clean else ""
    if not ext and stem in GENERIC_STEMS:
        return None
    return clean


def sniff_extension_from_bytes(magic: bytes | None, mime: str | None) -> str | None:
    if not magic or len(magic) < 4:
        return None
    if magic.startswith(b"%PDF-"):
        return "pdf"
    if magic[:4] == b"\x89PNG":
        return "png"
    if magic[:3] == b"\xff\xd8\xff":
        return "jpg"
    if magic[:2] == b"PK" and magic[2] in (3, 5):
        if mime and "android.package-archive" in mime.lower():
            return "apk"
        return "zip"
    return None


def map_mime_to_safe_extension(mime: str | None) -> str | None:
    norm = (mime or "").split(";", 1)[0].strip().lower()
    if not norm or norm in {"application/octet-stream", "application/unknown", "binary/octet-stream"}:
        return None
    ext = MIME_TO_EXT.get(norm)
    return None if ext == "bin" else ext


def ensure_non_bin_extension_before(name: str, mime: str, magic: bytes | None = None) -> str:
    sanitized = sanitize_file_name(name)
    raw_ext = sanitized.rsplit(".", 1)[1] if "." in sanitized else ""
    has_bin = raw_ext.lower() == "bin"
    valid_ext = extract_valid_extension(sanitized)
    if valid_ext is not None and not has_bin:
        return sanitized
    base = sanitized.rsplit(".", 1)[0] if has_bin else sanitized
    magic_ext = sniff_extension_from_bytes(magic, mime)
    if magic_ext:
        return f"{base}.{magic_ext}"
    mime_ext = map_mime_to_safe_extension(mime)
    if mime_ext:
        return f"{base}.{mime_ext}"
    return base


def ensure_non_bin_extension_after(
    name: str,
    mime: str,
    magic: bytes | None = None,
    from_content_disposition: bool = False,
) -> str:
    sanitized = sanitize_file_name(name)
    if from_content_disposition:
        return sanitized
    raw_ext = sanitized.rsplit(".", 1)[1] if "." in sanitized else ""
    has_bin = raw_ext.lower() == "bin"
    valid_ext = extract_valid_extension(sanitized)
    is_script = valid_ext is not None and valid_ext.lower() in SERVER_SCRIPT_EXTENSIONS
    if valid_ext is not None and not has_bin and not is_script:
        return sanitized
    base = sanitized.rsplit(".", 1)[0] if (has_bin or is_script) else sanitized
    if not base:
        base = f"download_{int(time.time() * 1000)}"
    magic_ext = sniff_extension_from_bytes(magic, mime)
    if magic_ext:
        return f"{base}.{magic_ext}"
    mime_ext = map_mime_to_safe_extension(mime)
    if mime_ext and (not is_script or mime_ext.lower() not in SERVER_SCRIPT_EXTENSIONS):
        return f"{base}.{mime_ext}"
    if is_script:
        return sanitized
    return base


def resolve_name(
    url: str,
    cd: str | None,
    mime: str | None,
    magic: bytes | None = None,
    after: bool = True,
) -> str:
    norm_mime = normalize_mime(url, mime)
    disp = parse_content_disposition(cd)
    fn = ensure_non_bin_extension_after if after else ensure_non_bin_extension_before
    if disp:
        return fn(disp, norm_mime, magic, True) if after else fn(disp, norm_mime, magic)
    url_name = extract_url_path_name(url)
    if url_name:
        return fn(url_name, norm_mime, magic, False) if after else fn(url_name, norm_mime, magic)
    ext = map_mime_to_safe_extension(norm_mime) or sniff_extension_from_bytes(magic, norm_mime)
    stem = "download_1700000000000"
    return f"{stem}.{ext}" if ext else stem


def main() -> None:
    verify_kotlin_constants()
    cases = [
        ("get.php + application/pdf", "https://example.com/get.php?id=3", None, "application/pdf", None, "get.pdf"),
        ("get.php + zip magic", "https://example.com/get.php?id=3", None, "application/octet-stream", b"PK\x03\x04rest", "get.zip"),
        ("get.php + unknown mime/magic", "https://example.com/get.php?id=3", None, "application/octet-stream", None, "get.php"),
        ("report.php + CD report.pdf", "https://example.com/report.php", 'attachment; filename="report.pdf"', "application/pdf", None, "report.pdf"),
        ("report.php + CD report.php (never touch)", "https://example.com/report.php", 'attachment; filename="report.php"', "application/pdf", b"%PDF-1.7", "report.php"),
        ("setup.apk", "https://example.com/files/setup.apk", None, "application/vnd.android.package-archive", None, "setup.apk"),
        ("document (no ext) + pdf", "https://example.com/files/document", None, "application/pdf", None, "document.pdf"),
        ("nothing at all", "https://example.com/", None, "application/octet-stream", None, "download_1700000000000"),
    ]
    print(f"{'Case':40} | {'Before':22} | {'After':22} | Status")
    print("-" * 98)
    for label, url, cd, mime, magic, expected in cases:
        before = resolve_name(url, cd, mime, magic, after=False)
        after = resolve_name(url, cd, mime, magic, after=True)
        assert after == expected, f"{label}: got {after!r}, expected {expected!r}"
        print(f"{label:40} | {before:22} | {after:22} | PASS")


if __name__ == "__main__":
    main()
