"""Inspect the public configuration URL referenced by zk 50.0.
No credentials, client impersonation, private API calls, media extraction or
configuration values are stored. Reachability is not playback authorization.
"""
import json
import pathlib
import urllib.request
import urllib.error
from urllib.parse import urlsplit

URL = "https://labs.easyapps.kz/apps/z3/config.json"
MAX = 256 * 1024

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def probe():
    report = {"source": "zk-public-configuration", "playback_verified": False}
    opener = urllib.request.build_opener(NoRedirect())
    try:
        req = urllib.request.Request(URL, headers={"Accept": "application/json", "User-Agent": "MusicDay public configuration compatibility check"})
        with opener.open(req, timeout=15) as response:
            report["http"] = response.status
            body = response.read(MAX + 1)
            if len(body) > MAX:
                report["result"] = "response_too_large"
                return report
            data = json.loads(body)
            report["root_type"] = type(data).__name__
            report["object_fields"] = len(data) if isinstance(data, dict) else 0
            report["array_entries"] = len(data) if isinstance(data, list) else 0
            # Only counts of public configuration categories; never print actual
            # keys, URLs, hostnames, tokens, response data or query parameters.
            counts = {k: 0 for k in ("language_fields", "server_fields", "documentation_fields", "playback_fields", "download_fields", "authentication_fields")}
            def walk(node, depth=0):
                if depth > 12:
                    return
                if isinstance(node, dict):
                    for key, value in node.items():
                        key = str(key).lower()
                        for category, terms in (
                            ("language_fields", ("language", "locale", "country", "region")),
                            ("server_fields", ("server", "host", "baseurl", "endpoint")),
                            ("documentation_fields", ("docs", "documentation", "openapi", "swagger")),
                            ("playback_fields", ("playback", "stream", "audio")),
                            ("download_fields", ("download", "offline")),
                            ("authentication_fields", ("auth", "secret", "token", "api_key", "apikey")),
                        ):
                            if any(term in key for term in terms):
                                counts[category] += 1
                        walk(value, depth + 1)
                elif isinstance(node, list):
                    for value in node[:1000]:
                        walk(value, depth + 1)
            walk(data)
            report["categories"] = counts
            report["result"] = "json_reachable"
    except urllib.error.HTTPError as error:
        report.update(http=error.code, result="server_declined_or_redirected")
    except Exception as error:
        report.update(result=type(error).__name__)
    return report

if __name__ == "__main__":
    report = probe()
    pathlib.Path("zk-config-report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))
