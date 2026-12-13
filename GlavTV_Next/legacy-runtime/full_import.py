#!/usr/bin/env python3
"""Prepare a private local compatibility runtime from the inspected FULL archive.

Only import source for explicitly authorized service IDs. Never import account
configuration, session data, executable binaries, update archives or credentials.
This operation does not start or execute providers.
"""
import hashlib
import json
import pathlib
import re
import shutil
import stat
import tempfile
import zipfile

ARCHIVE_SHA256 = "6e911adbdb513808b730afe9254a8ceeb1b09ebb4600446a86a80f322ee47081"
PREFIX = "GlavTV_FULL/www/GlavTV/"
COMMON = {"providers", "interfaces", "coretools", "tools", "lang", "templates"}
ROOT_FILES = {"index.php", "invoker.inc", "platform.ini", "version.xml", "def_rss.php", "logo.png", "favicon.ico", "xv-browser.xsl"}
EXTENSIONS = {"inc", "php", "tpl", "xml", "png", "jpg", "jpeg", "gif", "css", "js", "xsl", "html", "htm", "ico", "svg", "txt"}
ID = re.compile(r"[a-z][a-z0-9_]{0,40}\Z")
MAX_FILE = 2 * 1024 * 1024
MAX_TOTAL = 32 * 1024 * 1024


def source_path(name, allowed):
    if not name.startswith(PREFIX):
        return None
    relative = name[len(PREFIX):]
    parts = relative.split("/")
    if any(not re.fullmatch(r"[A-Za-z0-9._+ -]+", p) or p in (".", "..") for p in parts):
        return None
    if len(parts) == 1:
        return relative if relative in ROOT_FILES else None
    if parts[0] == "services":
        if len(parts) < 3 or parts[1] not in allowed | {"utils"}:
            return None
    elif parts[0] not in COMMON:
        return None
    ext = parts[-1].rsplit(".", 1)[-1].lower()
    if ext not in EXTENSIONS and not (ext == "ini" and "lang" in parts[:-1]):
        return None
    if relative == "services/kinovod/KinovodService.inc":
        return "services/kinovod/kinovodService.inc"
    return relative


def import_full(archive, target, allowed):
    archive, target = pathlib.Path(archive), pathlib.Path(target)
    allowed = set(allowed)
    if not allowed or any(not ID.fullmatch(x) or x == "utils" for x in allowed):
        raise ValueError("Explicit authorized module IDs required")
    if target.exists():
        raise ValueError("Choose a new private runtime directory")
    with archive.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != ARCHIVE_SHA256:
            raise ValueError("Archive is not the inspected FULL source pack")
    target.parent.mkdir(parents=True, exist_ok=True)
    stage = pathlib.Path(tempfile.mkdtemp(prefix=".glavtv-full-", dir=target.parent))
    total, seen = 0, set()
    try:
        core = stage / "www/GlavTV"
        with zipfile.ZipFile(archive) as z:
            if len(z.infolist()) > 10000:
                raise ValueError("Archive entry limit")
            for info in z.infolist():
                if info.is_dir():
                    continue
                name = source_path(info.filename, allowed)
                if name is None:
                    continue
                if name in seen or stat.S_ISLNK(info.external_attr >> 16) or not 0 <= info.file_size <= MAX_FILE:
                    raise ValueError("Unsafe or duplicate source entry")
                seen.add(name)
                total += info.file_size
                if total > MAX_TOTAL:
                    raise ValueError("Source pack too large")
                out = core / name
                out.parent.mkdir(parents=True, exist_ok=True)
                with z.open(info) as inp, out.open("xb") as dst:
                    payload = inp.read(MAX_FILE + 1)
                    if len(payload) != info.file_size:
                        raise ValueError("Source length mismatch")
                    dst.write(payload)
        missing = sorted(x for x in allowed if "services/"+x+"/"+x+"Service.inc" not in seen)
        required = {"index.php", "invoker.inc", "platform.ini", "interfaces/channel.inc"}
        if not required <= seen:
            raise ValueError("Original framework incomplete")
        platform = core / "platform.ini"
        content, n = re.subn(r"(?m)^useLocalPath\s*=\s*1\s*$", "useLocalPath = 0", platform.read_text(encoding="utf-8"))
        if n != 1:
            raise ValueError("Unexpected platform config")
        platform.write_text(content, encoding="utf-8")
        (stage / "www/GlavTV-cfg").mkdir()
        (stage / "php-server/tmp").mkdir(parents=True)
        # No automatic approval: only the user's separately reviewed policy enables a module.
        (stage / "approved-services.json").write_text("[]\n", encoding="utf-8")
        report = {"imported": sorted(allowed - set(missing)), "missing": missing,
                  "files": len(seen), "bytes": total, "catalogues_verified": 0}
        (stage / "import-report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
        if target.exists():
            raise ValueError("Target appeared during import")
        stage.rename(target)
        return report
    finally:
        if stage.exists():
            shutil.rmtree(stage)
