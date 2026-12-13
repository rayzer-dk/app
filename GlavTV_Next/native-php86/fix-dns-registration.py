#!/usr/bin/env python3
"""Align PHP 8.6 DNS declarations/registrations with their implementation guards.

Only applies to the pinned PHP release, and fails closed on upstream changes.
No placeholder functions; ordinary hostname resolution and dns_check_record remain.
"""
from pathlib import Path
import sys

GUARD = "#if (defined(PHP_WIN32) || (defined(HAVE_DNS_SEARCH_FUNC) && defined(HAVE_FULL_DNS_FUNCS)))"

def once(s, old, new):
    if s.count(old) != 1:
        raise ValueError("Unexpected upstream DNS block: " + old[:80])
    return s.replace(old, new, 1)

def patch(root):
    stub = root / "ext/standard/basic_functions.stub.php"
    header = root / "ext/standard/basic_functions_arginfo.h"
    st = stub.read_text()
    hd = header.read_text()
    # Close the existing basic-DNS guard before the advanced DNS declarations.
    old = 'function checkdnsrr(string $hostname, string $type = "MX"): bool {}\n\n'
    st = once(st, old, old + "#endif\n\n" + GUARD + "\n")
    # Match the generated header's three separate sections: arginfo,
    # C declarations and the actual registration table.
    for old in (
        "#define arginfo_checkdnsrr arginfo_dns_check_record\n\n",
        "ZEND_FUNCTION(dns_check_record);\n",
        '\tZEND_RAW_FENTRY("checkdnsrr", zif_dns_check_record, arginfo_checkdnsrr, 0, NULL, NULL)\n',
    ):
        hd = once(hd, old, old + "#endif\n" + GUARD + "\n")
    # Both files must agree, including if upstream regenerates arginfo later.
    stub.write_text(st)
    header.write_text(hd)
    print("PHP86_ANDROID_DNS_REGISTRATION_OK")

if __name__ == "__main__":
    patch(Path(sys.argv[1]))
