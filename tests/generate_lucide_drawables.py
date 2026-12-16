#!/usr/bin/env python3
"""Convert the vendored, unmodified Lucide SVGs to Android VectorDrawable.
No network access or third-party Python packages are needed.
"""
import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
UPSTREAM = ROOT / "third_party/lucide/0.468.0"
DRAWABLE = ROOT / "app/src/main/res/drawable"
MAPPING = json.loads((UPSTREAM / "mapping.json").read_text(encoding="utf-8"))
ANDROID = "http://schemas.android.com/apk/res/android"
SVG = "{http://www.w3.org/2000/svg}"

def number(value):
    return format(float(value), ".12g")

def numbers(*values):
    return " ".join(number(v) for v in values)

def path_data(node):
    tag = node.tag.removeprefix(SVG)
    a = node.attrib
    def val(k, default=0):
        return float(a.get(k, default))
    if tag == "path":
        return a["d"]
    if tag == "line":
        return "M" + numbers(val("x1"), val("y1")) + " L" + numbers(val("x2"), val("y2"))
    if tag in ("polyline", "polygon"):
        coords = [float(v) for v in re.split(r"[\s,]+", a["points"].strip())]
        assert len(coords) >= 4 and len(coords) % 2 == 0
        return "M" + numbers(*coords[:2]) + " L" + numbers(*coords[2:]) + (" Z" if tag == "polygon" else "")
    if tag in ("circle", "ellipse"):
        cx, cy = val("cx"), val("cy")
        rx = val("r") if tag == "circle" else val("rx")
        ry = rx if tag == "circle" else val("ry")
        return ("M" + numbers(cx-rx, cy) + " a" + numbers(rx, ry, 0, 1, 0, 2*rx, 0)
                + " a" + numbers(rx, ry, 0, 1, 0, -2*rx, 0) + " Z")
    if tag == "rect":
        x,y,w,h = val("x"),val("y"),val("width"),val("height")
        rx = min(val("rx", a.get("ry", 0)), w/2)
        ry = min(val("ry", rx), h/2)
        if rx == 0 or ry == 0:
            return "M"+numbers(x,y)+" H"+number(x+w)+" V"+number(y+h)+" H"+number(x)+" Z"
        return ("M"+numbers(x+rx,y)+" H"+number(x+w-rx)
                +" A"+numbers(rx,ry,0,0,1,x+w,y+ry)+" V"+number(y+h-ry)
                +" A"+numbers(rx,ry,0,0,1,x+w-rx,y+h)+" H"+number(x+rx)
                +" A"+numbers(rx,ry,0,0,1,x,y+h-ry)+" V"+number(y+ry)
                +" A"+numbers(rx,ry,0,0,1,x+rx,y)+" Z")
    raise ValueError(f"Unsupported SVG element: {tag}")

def generate(name, upstream):
    svg = ET.parse(UPSTREAM / (upstream + ".svg")).getroot()
    assert svg.tag == SVG+"svg" and svg.attrib["viewBox"] == "0 0 24 24"
    assert svg.attrib["stroke-width"] == "2"
    assert svg.attrib["stroke-linecap"] == "round"
    assert svg.attrib["stroke-linejoin"] == "round"
    assert svg.attrib["fill"] == "none"
    assert svg.attrib["stroke"] == "currentColor"
    vector = ET.Element("vector", {"xmlns:android":ANDROID, "android:width":"24dp", "android:height":"24dp",
                                   "android:viewportWidth":"24", "android:viewportHeight":"24"})
    for node in svg:
        assert not list(node), "Nested SVG element not supported"
        assert not ({"transform", "style", "stroke", "stroke-width", "fill", "opacity"} & node.attrib.keys()), "Unsupported SVG styling"
        filled = name == "heart_filled"
        ET.SubElement(vector, "path", {"android:pathData":path_data(node),
            "android:fillColor":"#FFFFFFFF" if filled else "#00000000",
            "android:strokeColor":"#FFFFFFFF", "android:strokeWidth":"2",
            "android:strokeLineCap":"round", "android:strokeLineJoin":"round"})
    ET.indent(vector, space=" ")
    return ET.tostring(vector, encoding="unicode")+"\n"

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="Fail if generated resources differ from upstream")
    args = parser.parse_args()
    failures=[]
    for name, upstream in sorted(MAPPING.items()):
        path = DRAWABLE / (name+".xml")
        expected = generate(name, upstream)
        if args.check:
            if not path.is_file() or path.read_text(encoding="utf-8") != expected:
                failures.append(str(path.relative_to(ROOT)))
        else:
            path.write_text(expected,encoding="utf-8")
    used=set()
    for path in (ROOT / "app/src/main").rglob("*"):
        if path.suffix not in (".kt",".java",".xml"): continue
        src=path.read_text(encoding="utf-8")
        used.update(re.findall(r"(?:R\.drawable\.|@drawable/)(lucide_[a-z0-9_]+|heart_filled)\b",src))
    unknown=sorted(used-set(MAPPING))
    if unknown:
        failures.append("Unmapped UI icons: "+", ".join(unknown))
    if failures:
        print("\n".join(failures),file=sys.stderr)
        return 1
    print(f"Verified {len(MAPPING)} Lucide vector resources from {len(set(MAPPING.values()))} upstream SVGs; {len(used)} referenced UI icons.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
