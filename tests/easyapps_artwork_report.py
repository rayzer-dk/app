"""Report only image field names and hosts from public catalogue responses."""
import collections
import json
import sys
from urllib.parse import urlsplit

lang, filename = sys.argv[1:3]
fields = {"image", "cover", "artwork", "imageurl", "image_url", "coverurl", "cover_url", "artwork_url", "thumbnail", "picture", "photo"}
try:
    with open(filename, encoding="utf-8-sig") as src:
        rows = json.load(src)
    if not isinstance(rows, list):
        raise ValueError("not a list")
    keys = collections.Counter()
    populated = collections.Counter()
    hosts = collections.Counter()
    for row in rows:
        if not isinstance(row, dict):
            continue
        for key, value in row.items():
            if key.lower() not in fields and not any(x in key.lower() for x in ("image", "cover", "thumb", "artwork", "picture", "photo")):
                continue
            keys[key] += 1
            if not value:
                continue
            populated[key] += 1
            values = value.values() if isinstance(value, dict) else [value]
            for item in values:
                if isinstance(item, str):
                    parsed = urlsplit(item)
                    hosts[parsed.hostname or "(relative/non-URL)"] += 1
    print(lang, "rows=", len(rows), "artwork_fields=", dict(keys), "nonempty=", dict(populated), "hosts=", dict(hosts))
except (OSError, ValueError, UnicodeError) as exc:
    print(lang, "artwork diagnostics unavailable:", type(exc).__name__)
