#!/usr/bin/env python3
"""CI only (GitHub Actions emulator job). Pixel and APK checks for the Mirage 6.1.2 fixes.

  ci_assets.py logo-apk    <apk>  the packaged Google drawable has all four G colours
  ci_assets.py logo-screen <png>  the screen shows all four G colours (raw screencap)
  ci_assets.py map-screen  <png>  the map screen shows land on an ocean background

A raw `adb exec-out screencap` file is a short header (width, height, format, maybe colour space)
followed by w*h*4 bytes, so the pixels are taken from the end of the file and both BGRA and RGBA
orders are tried.
"""
import struct
import sys
import zipfile

BLUE = (0x42, 0x85, 0xF4)
RED = (0xEA, 0x43, 0x35)
YELLOW = (0xFB, 0xBC, 0x05)
GREEN = (0x34, 0xA8, 0x53)
HUES = {
    "blue #4285F4": BLUE,
    "red #EA4335": RED,
    "yellow #FBBC05": YELLOW,
    "green #34A853": GREEN,
}
LAND = (0x3E, 0x50, 0x68)
OCEAN = (0x12, 0x20, 0x2E)
TOL = 14
MIN_HUE = 20
MIN_LAND = 5000
MIN_OCEAN = 500


def load(path):
    data = open(path, "rb").read()
    if len(data) < 16:
        return None
    w, h, _fmt = struct.unpack("<III", data[:12])
    if w <= 0 or h <= 0 or len(data) < w * h * 4 + 12:
        return None
    # The header is 12 bytes on older releases and 16 on newer ones; the pixels are the last w*h*4.
    px = data[len(data) - w * h * 4:]
    return w, h, px


def near(a, b, t=TOL):
    return all(abs(a[i] - b[i]) <= t for i in range(3))


def count(px, w, h, target, swap=False):
    n = 0
    step = 4
    for i in range(0, w * h * step, step):
        p = (px[i + 2], px[i + 1], px[i]) if swap else (px[i], px[i + 1], px[i + 2])
        if near(p, target):
            n += 1
    return n


def logo_apk(apk):
    z = zipfile.ZipFile(apk)
    names = [n for n in z.namelist() if "ic_brand_google" in n or "logo_google" in n]
    if not names:
        print("FAIL: the Google drawable is not in the APK")
        return 1
    blob = b"".join(z.read(n) for n in names)
    missing = []
    for name, rgb in (("blue", BLUE), ("red", RED), ("yellow", YELLOW), ("green", GREEN)):
        argb = (0xFF000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]).to_bytes(4, "little")
        rgb_only = bytes(rgb)
        if argb not in blob and rgb_only not in blob:
            missing.append("%s #%02X%02X%02X" % ((name,) + rgb))
    print("checked %d drawable entr%s" % (len(names), "y" if len(names) == 1 else "ies"))
    if missing:
        print("FAIL: colours missing from the APK: " + ", ".join(missing))
        return 1
    print("OK: the 4-colour Google G is in the APK")
    return 0


def logo_screen(png):
    img = load(png)
    if not img:
        print("FAIL: bad screenshot")
        return 1
    w, h, px = img
    for swap in (False, True):
        counts = {k: count(px, w, h, v, swap) for k, v in HUES.items()}
        if all(c >= MIN_HUE for c in counts.values()):
            print("Google tile pixels: " + ", ".join("%s=%d" % (k, counts[k]) for k in HUES))
            print("OK: all four Google colours are on screen")
            return 0
    counts = {k: count(px, w, h, v) for k, v in HUES.items()}
    print("Google tile pixels: " + ", ".join("%s=%d" % (k, counts[k]) for k in HUES))
    print("top colours: " + top(px, w, h))
    print("FAIL: the Google tile is not the four-colour G")
    return 1


def top(px, w, h, n=12):
    seen = {}
    for i in range(0, w * h * 4, 4):
        k = bytes(px[i:i + 3])
        seen[k] = seen.get(k, 0) + 1
    best = sorted(seen.items(), key=lambda kv: -kv[1])[:n]
    return ", ".join("#%02X%02X%02X=%d" % (k[0], k[1], k[2], c) for k, c in best)


def map_screen(png):
    img = load(png)
    if not img:
        print("FAIL: bad screenshot")
        return 1
    w, h, px = img
    best = None
    for swap in (False, True):
        land = count(px, w, h, LAND, swap)
        ocean = count(px, w, h, OCEAN, swap)
        if best is None or land + ocean > best[0] + best[1]:
            best = (land, ocean, swap)
    land, ocean, swap = best
    print("map pixels (swap=%s): land #3E5068=%d ocean #12202E=%d" % (swap, land, ocean))
    if land < MIN_LAND:
        print("top colours: " + top(px, w, h))
        print("FAIL: land covers too few pixels (%d < %d)" % (land, MIN_LAND))
        return 1
    if ocean < MIN_OCEAN:
        print("FAIL: ocean colour missing (%d < %d)" % (ocean, MIN_OCEAN))
        return 1
    print("OK: the map drew land on an ocean background")
    return 0


def main(argv):
    if len(argv) < 3:
        print("usage: ci_assets.py <logo-apk|logo-screen|map-screen> <file>")
        return 2
    return {"logo-apk": logo_apk, "logo-screen": logo_screen, "map-screen": map_screen}[argv[1]](argv[2])


if __name__ == "__main__":
    sys.exit(main(sys.argv))
