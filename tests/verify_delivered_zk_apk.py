"""Verify the shipped APK by tapping real rows, not by injecting MediaItems."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = "dk.musicday.app"
TIME = re.compile(r"^(\d+(?::\d\d){1,2}) / \d+(?::\d\d){1,2}$")


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=18)


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/musicday-test.xml")
    return ET.fromstring(adb("exec-out", "cat", "/sdcard/musicday-test.xml"))


def wait_for(predicate, seconds, what):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            result = predicate(screen())
            if result is not None:
                return result
        except (ET.ParseError, subprocess.SubprocessError):
            pass
        time.sleep(0.5)
    raise AssertionError(what)


def tap(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node["bounds"]))
    assert x2 > x1 and y2 > y1, "The selected control is not visible"
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def text_is(root, value):
    return [n.attrib for n in root.iter("node") if n.get("text") == value and n.get("package") == PKG]


def click_text(value):
    tap(wait_for(lambda root: next(iter(text_is(root, value)), None), 30, "Missing control: " + value))


def row(root):
    for rv in root.iter("node"):
        if rv.get("class") != "androidx.recyclerview.widget.RecyclerView":
            continue
        for item in rv.findall("node"):
            if item.get("clickable") != "true":
                continue
            labels = [n.attrib for n in item.iter("node") if n.get("text")]
            if len(labels) >= 2 and not any(" · поиск записи" in n["text"] or " · каталог" in n["text"] for n in labels):
                return labels[0]
    return None


def position(root):
    for n in root.iter("node"):
        m = TIME.fullmatch(n.get("text", ""))
        if m and n.get("package") == PKG:
            value = 0
            for part in m[1].split(":"):
                value = value * 60 + int(part)
            return value
    return None


def check(language, label, previous_title):
    click_text(label)
    selected = wait_for(lambda root: current_row(root, previous_title), 65, "No playable visible row: " + language)
    title = selected["text"]
    tap(selected)
    # The catalog title is already visible. A second occurrence means the
    # actual mini-player picked up the tapped row.
    mini = wait_for(lambda root: mini_player(root, title), 45, "Tap did not select the same track: " + language)
    tap(mini)
    start = wait_for(position, 35, "The player did not show a duration: " + language)
    end = wait_for(lambda root: advancing_position(root, start), 30, "Audio progress did not advance: " + language)
    print(f"{language}: selected tapped row; position {start}s -> {end}s", flush=True)
    adb("shell", "input", "keyevent", "4")
    adb("shell", "input", "keyevent", "127")
    return title


def current_row(root, previous_title):
    candidate = row(root)
    return candidate if candidate is not None and candidate["text"] != previous_title else None


def mini_player(root, title):
    matches = text_is(root, title)
    if len(matches) >= 2:
        return max(matches, key=lambda match: int(re.findall(r"\d+", match["bounds"])[1]))
    return None


def advancing_position(root, start):
    value = position(root)
    return value if value is not None and value >= start + 2 else None


adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity")
click_text("ЗК · музыка")
first = check("RU", "Русская", None)
check("UK", "Українська", first)
