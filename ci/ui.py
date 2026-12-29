#!/usr/bin/env python3
"""Tiny helper for ci/emulator_check.sh: reads uiautomator XML dumps and finds tap targets.

Usage:
  ui.py find <xml> <label> [exact|contains]   -> prints "x y"
  ui.py newtexts <before.xml> <after.xml>      -> prints "x y|text" for each new text/desc
"""
import html
import re
import sys

NODE_RE = re.compile(r"<node [^>]*>")
ATTR_RE = {
    "text": re.compile(r'text="([^"]*)"'),
    "desc": re.compile(r'content-desc="([^"]*)"'),
    "bounds": re.compile(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'),
}


def nodes(path):
    try:
        xml = open(path, encoding="utf-8", errors="ignore").read()
    except OSError:
        return []
    out = []
    for m in NODE_RE.finditer(xml):
        n = m.group(0)
        b = ATTR_RE["bounds"].search(n)
        if not b:
            continue
        t = html.unescape(ATTR_RE["text"].search(n).group(1)) if ATTR_RE["text"].search(n) else ""
        d = html.unescape(ATTR_RE["desc"].search(n).group(1)) if ATTR_RE["desc"].search(n) else ""
        x1, y1, x2, y2 = map(int, b.groups())
        out.append({"text": t, "desc": d, "x": (x1 + x2) // 2, "y": (y1 + y2) // 2,
                    "w": x2 - x1, "h": y2 - y1})
    return out


def cmd_find(path, label, mode):
    label_l = label.strip().lower()
    cands = []
    for n in nodes(path):
        for value in (n["text"], n["desc"]):
            v = value.strip().lower()
            if not v:
                continue
            hit = (v == label_l) if mode == "exact" else (label_l in v)
            if hit:
                cands.append(n)
                break
    if not cands:
        return 1
    # Bottom-most match: tab labels live in the bottom bar, popup items above the fold are lower than titles.
    best = max(cands, key=lambda n: (n["y"], n["w"] * n["h"]))
    print(best["x"], best["y"])
    return 0


def cmd_newtexts(before, after):
    old = set()
    for n in nodes(before):
        for v in (n["text"], n["desc"]):
            if v.strip():
                old.add(v.strip())
    seen = set()
    for n in nodes(after):
        for v in (n["text"], n["desc"]):
            v = v.strip()
            if not v or v in old or v in seen:
                continue
            seen.add(v)
            print(f'{n["x"]} {n["y"]}|{v}')
    return 0


def main():
    if len(sys.argv) >= 4 and sys.argv[1] == "find":
        mode = sys.argv[4] if len(sys.argv) > 4 else "exact"
        sys.exit(cmd_find(sys.argv[2], sys.argv[3], mode))
    if len(sys.argv) >= 4 and sys.argv[1] == "newtexts":
        sys.exit(cmd_newtexts(sys.argv[2], sys.argv[3]))
    print(__doc__)
    sys.exit(2)


if __name__ == "__main__":
    main()
