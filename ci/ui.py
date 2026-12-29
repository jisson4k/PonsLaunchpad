#!/usr/bin/env python3
"""Tiny helper for ci/emulator_check.sh: reads uiautomator XML dumps, screenshots and finds tap targets.

Usage:
  ui.py find <xml> <label> [exact|contains]   -> prints "x y"
  ui.py newtexts <before.xml> <after.xml>      -> prints "x y|text" for each new text/desc
  ui.py rows <screenshot.png>                  -> prints "x y" for each text row of an open dropdown
                                                  popup (MIUIX popups are separate windows that
                                                  uiautomator does not dump, so they are read from
                                                  the screenshot: bright popup panel, dark text bands).
"""
import html
import re
import struct
import sys
import zlib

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


def read_png_gray(path):
    """Decode an 8-bit RGB/RGBA PNG (adb screencap output) into a grayscale byte array."""
    data = open(path, "rb").read()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    pos = 8
    idat = b""
    w = h = ct = 0
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        chunk = data[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b"IHDR":
            w, h, bd, ct, _, _, inter = struct.unpack(">IIBBBBB", chunk)
            if bd != 8 or inter != 0 or ct not in (2, 6):
                raise ValueError("unsupported PNG")
        elif typ == b"IDAT":
            idat += chunk
        elif typ == b"IEND":
            break
    raw = zlib.decompress(idat)
    ch = 4 if ct == 6 else 3
    stride = w * ch
    out = bytearray(w * h)
    prev = bytearray(stride)
    p = 0
    for y in range(h):
        f = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if f == 1:
            for i in range(ch, stride):
                line[i] = (line[i] + line[i - ch]) & 255
        elif f == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 255
        elif f == 3:
            for i in range(stride):
                a = line[i - ch] if i >= ch else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 255
        elif f == 4:
            for i in range(stride):
                a = line[i - ch] if i >= ch else 0
                b = prev[i]
                c = prev[i - ch] if i >= ch else 0
                pa = abs(b - c)
                pb = abs(a - c)
                pc = abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 255
        prev = line
        base = y * w
        for x in range(w):
            j = x * ch
            out[base + x] = (line[j] * 299 + line[j + 1] * 587 + line[j + 2] * 114) // 1000
    return w, h, out


def cmd_rows(path):
    """Find the text rows of an open dropdown popup in a screenshot."""
    w, h, g = read_png_gray(path)
    # Popup panel = rows with a wide bright (>=240) run; the screen behind it is dimmed.
    bright_rows = [y for y in range(h) if sum(1 for x in range(w) if g[y * w + x] >= 240) >= 300]
    if not bright_rows:
        return 1
    # Longest contiguous run of bright rows is the popup.
    runs = []
    start = prev = bright_rows[0]
    for y in bright_rows[1:]:
        if y - prev > 12:
            runs.append((start, prev))
            start = y
        prev = y
    runs.append((start, prev))
    y0, y1 = max(runs, key=lambda r: r[1] - r[0])
    if y1 - y0 < 150:
        return 1
    ym = (y0 + y1) // 2
    xs = [x for x in range(w) if g[ym * w + x] >= 240]
    x0, x1 = min(xs), max(xs)
    # A popup is a narrow bright panel; a normal screen has bright rows across the whole width or a bright margin.
    if x0 < w // 5 or x1 > w * 97 // 100 or x1 - x0 < w // 3:
        return 1
    margin = [g[ym * w + x] for x in range(0, max(1, x0 - 30))]
    if sum(margin) // len(margin) > 210:
        return 1
    xc = (x0 + x1) // 2
    lo, hi = x0 + 70, max(x0 + 71, x1 - 40)
    bands = []
    for y in range(y0, y1 + 1):
        # < 150 catches both normal (dark) rows and the currently selected row, which is drawn in blue (luma ~120).
        dark = [x for x in range(lo, hi) if g[y * w + x] < 150]
        if len(dark) > 12 and dark[-1] - dark[0] > 40:
            if bands and y - bands[-1][1] <= 10:
                bands[-1][1] = y
            else:
                bands.append([y, y])
    rows = []
    for a, b in bands:
        c = (a + b) // 2
        if b - a < 10 or c - y0 < 40 or y1 - c < 20:
            continue
        rows.append(f"{xc} {c}")
    if len(rows) < 2:
        return 1
    print("\n".join(rows))
    return 0


def main():
    if len(sys.argv) >= 4 and sys.argv[1] == "find":
        mode = sys.argv[4] if len(sys.argv) > 4 else "exact"
        sys.exit(cmd_find(sys.argv[2], sys.argv[3], mode))
    if len(sys.argv) >= 4 and sys.argv[1] == "newtexts":
        sys.exit(cmd_newtexts(sys.argv[2], sys.argv[3]))
    if len(sys.argv) >= 3 and sys.argv[1] == "rows":
        sys.exit(cmd_rows(sys.argv[2]))
    print(__doc__)
    sys.exit(2)


if __name__ == "__main__":
    main()
