"""Reproduce the portable Danskdag edition from the pinned 3.1.2 client."""
from pathlib import Path
import base64, hashlib, json, os, re, struct, subprocess, sys, tempfile, zipfile

VERSION = "3.1.2"
SITE = "https://danskdag.gontagro.chatgpt.site"
SCRIPT = f"/app-{VERSION}.js"
HTML_SHA = "57b469c609b47e472ba6e75edf7a8a5a0d2034469e8bb6a3ee234455c570583f"
SCRIPT_SHA = "0cf7cb2384c1227cf1208ac4fa7c9be307eeb12afa92e2ff0858ec0fbae99cf8"
HERE = Path(__file__).resolve().parent

def require(test, error):
    if not test:
        raise ValueError(error)

def download(path):
    return subprocess.check_output(["curl", "--silent", "--show-error", "--fail", "--retry", "3",
                                    "--connect-timeout", "12", "--max-time", "50",
                                    "--user-agent", "Mozilla/5.0", SITE + path])

def normalize(html):
    edge = rb'<script>\(function\(\)\{function c\(\)\{var b=a\.contentDocument[^\r\n]*?window\.__CF\$cv\$params[^\r\n]*?</script>(?=</body>)'
    return re.sub(edge, b'', html)

def verify(data, expected, what):
    require(hashlib.sha256(data).hexdigest() == expected, f"Unexpected content for {what}")

def package(html_bytes, script_bytes, output):
    html_bytes = normalize(html_bytes)
    verify(html_bytes, HTML_SHA, "index.html")
    verify(script_bytes, SCRIPT_SHA, SCRIPT)
    html = html_bytes.decode("utf-8")
    script = script_bytes.decode("utf-8")
    require(f"""const APP_VERSION='{VERSION}';""" in script, "Wrong script version")
    require(not re.search(r"</script\b", script, re.I), "Unsafe closing script element")
    require("function isOfflineEdition" in script, "Original offline mode missing")
    assets = json.loads(re.search(r'^globalThis\.DANSKDAG_ASSETS=(\{[^\n]*\});$', script, re.M)[1])
    icon = base64.b64decode(assets["/icon-192.png"].split(",", 1)[1], validate=True)
    require(icon[:8] == b"\x89PNG\r\n\x1a\n" and struct.unpack(">II", icon[16:24]) == (192, 192), "Unexpected launcher icon")
    ico = struct.pack("<HHHBBBBHHII", 0, 1, 1, 192, 192, 0, 0, 1, 32, len(icon), 22) + icon
    html = html.replace('data-offline="false"', 'data-offline="true"')
    html = html.replace('data-push="on"', 'data-push="off"')
    html = html.replace(f'<link rel="preload" href="{SCRIPT}" as="script">', "")
    html = re.sub(r'<link\b[^>]*\brel="(?:manifest|apple-touch-icon)"[^>]*>', "", html)
    csp = ("default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "
           "img-src data: blob:; media-src blob:; connect-src 'none'; worker-src blob:; base-uri 'none'; form-action 'none'")
    html, count = re.subn(r'<meta http-equiv="Content-Security-Policy"[^>]*>',
                         lambda _: f'<meta http-equiv="Content-Security-Policy" content="{csp}">', html)
    require(count == 1, "Expected single application CSP")
    html = html.replace(f'<script defer src="{SCRIPT}"></script>', f"<script>{script}</script>")
    require('<script src=' not in html and f'<script>{script}</script>' in html, "Package still needs a script from the server")
    readme = (f"Danskdag {VERSION}\n\n"
              "Розпакуйте архів і відкрийте Danskdag.html у браузері. Уроки, словник і локальний прогрес працюють без сервера. "
              "Цей випуск не включає фонові сповіщення, синхронізацію або голосові моделі Piper. "
              "Вимова залежить від установленого в системі датського голосу. "
              "Перед заміною старої версії експортуйте прогрес.\n")
    members = {"Danskdag.html": html.encode("utf-8"), "Danskdag.ico": ico, "README_START.txt": readme.encode("utf-8"),
               "Start_Danskdag.cmd": b'@echo off\r\nstart "" "%~dp0Danskdag.html"\r\n'}
    for notice in sorted((HERE / "notices").glob("*.txt")):
        members[notice.name] = notice.read_bytes()
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for name, data in sorted(members.items()):
            entry = zipfile.ZipInfo(name, (2026, 12, 14, 0, 0, 0))
            entry.external_attr = 0o100644 << 16
            z.writestr(entry, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    with zipfile.ZipFile(output) as z:
        require(z.testzip() is None, "Archive failed CRC check")
    return output

if __name__ == "__main__":
    offline_inputs = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    h = (offline_inputs / "index.html").read_bytes() if offline_inputs else download("/open")
    js = (offline_inputs / "app.js").read_bytes() if offline_inputs else download(SCRIPT)
    print(package(h, js, Path(f"Danskdag_Offline_v{VERSION}.zip")))
