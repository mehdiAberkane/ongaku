"""Generates Ongaku's adaptive icon: the kanji 音楽 (music) in line art inside a record, a play
triangle in place of the 白 of 楽, a waveform below, with a pink-to-orange gradient on a night-blue
background.

Usage: python tools/logo.py app/src/main/res/drawable [preview.svg]
The optional SVG is a preview of the full icon, to look at in a browser.
"""
import math
import re
import sys
import pathlib

NL = chr(10)
BACKGROUND = "#1D2130"
# Gradient from the bottom left (pink) to the top right (orange).
STOPS = [(0.0, "#E8436E"), (0.5, "#F2643F"), (1.0, "#F9B44A")]
GRADIENT = (27.0, 81.0, 81.0, 27.0)  # startX, startY, endX, endY
MONO = "#FF000000"
STROKE = 2.3
CX, CY = 54.0, 54.0


def f(v):
    return ("%.2f" % v).rstrip("0").rstrip(".")


def point(r, deg):
    """Point of the circle of radius r, deg measured clockwise from 3 o'clock (screen coordinates)."""
    a = math.radians(deg)
    return CX + r * math.cos(a), CY + r * math.sin(a)


def arc(r, start, end):
    """Clockwise arc from start to end degrees."""
    x0, y0 = point(r, start)
    x1, y1 = point(r, end)
    large = 1 if (end - start) % 360 > 180 else 0
    return f"M{f(x0)},{f(y0)} A{f(r)},{f(r)} 0 {large},1 {f(x1)},{f(y1)}"


def line(x0, y0, x1, y1):
    return f"M{f(x0)},{f(y0)} L{f(x1)},{f(y1)}"


# The record: an outer ring open on the right, where the last stroke of 楽 leaves it, and grooves.
RECORD = [
    arc(27, 22, 333),
    arc(22.5, 238, 298),
    arc(22.5, 28, 72),
    arc(18.5, 300, 330),
]

# 音: 立 above 日; its long stroke runs out of the record on the left.
ON = [
    line(43, 39.5, 43, 42),
    line(37.5, 43.5, 48.5, 43.5),
    line(39.6, 45.6, 40.6, 48),
    line(46.4, 45.6, 45.4, 48),
    line(24.5, 49.5, 51.5, 49.5),
    "M37.5,53 L48.5,53 L48.5,63.5 L37.5,63.5 Z",
    line(37.5, 58.2, 48.5, 58.2),
]

# 楽: a play triangle in place of 白, two strokes on each side, then 木 whose right sweep curls out.
GAKU = [
    "M61.8,39.8 L61.8,48.2 L69,44 Z",
    line(57.2, 40.6, 58.6, 42.8),
    line(56.8, 45.2, 58.2, 47.4),
    line(73.6, 40.6, 72.2, 42.8),
    line(74, 45.2, 72.6, 47.4),
    line(55.5, 51, 75.5, 51),
    line(65.4, 50, 65.4, 64.5),
    "M64.8,53.2 C62.5,56.5 59.8,59.3 56.6,61.4",
    "M66,53.2 C69,57.5 73.5,61.5 78.5,59.8 C82,58.6 84.2,54.6 85.6,50.6",
]

# A short waveform under the two kanji.
WAVE = ["M39,70 L45.5,70 L47.3,67.8 L49.8,72.6 L52.4,66.6 L55,72 L57,69 L58.8,70 L63,70"]

def raised(paths, dy):
    """The same paths moved up by dy: the kanji sit a little above the centre, the wave below."""
    def move(m):
        return f"{m.group(1)},{f(float(m.group(2)) - dy)}"
    return [re.sub(r"(-?[0-9.]+),(-?[0-9.]+)", move, d) for d in paths]


GROUPS = [RECORD, raised(ON, 2), raised(GAKU, 2), WAVE]


def gradient_attr():
    x0, y0, x1, y1 = GRADIENT
    items = [f'                <item android:offset="{f(o)}" android:color="#FF{c[1:]}" />' for o, c in STOPS]
    return NL.join([
        '        <aapt:attr name="android:strokeColor">',
        f'            <gradient android:type="linear" android:startX="{f(x0)}" android:startY="{f(y0)}"'
        f' android:endX="{f(x1)}" android:endY="{f(y1)}">',
        *items,
        "            </gradient>",
        "        </aapt:attr>",
    ])


def path(d, color=None):
    common = (f'android:strokeWidth="{f(STROKE)}" android:strokeLineCap="round"'
              f' android:strokeLineJoin="round" android:pathData="{d}"')
    if color:
        return f'    <path android:strokeColor="{color}" {common} />'
    return NL.join([f"    <path {common}>", gradient_attr(), "    </path>"])


def vector(comment, body, aapt):
    head = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} -->",
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"']
    if aapt:
        head.append('    xmlns:aapt="http://schemas.android.com/aapt"')
    head += ['    android:width="108dp"', '    android:height="108dp"',
             '    android:viewportWidth="108"', '    android:viewportHeight="108">']
    return NL.join(head + body + ["</vector>", ""])


def background():
    return NL.join([
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Fond bleu nuit du logo. Généré par tools/logo.py. -->",
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">',
        f'    <solid android:color="{BACKGROUND}" />',
        "</shape>",
        "",
    ])


def preview():
    x0, y0, x1, y1 = GRADIENT
    stops = "".join(f'<stop offset="{f(o)}" stop-color="{c}"/>' for o, c in STOPS)
    paths = "".join(f'<path d="{" ".join(g)}"/>' for g in GROUPS)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432">'
            f'<defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="{f(x0)}" y1="{f(y0)}"'
            f' x2="{f(x1)}" y2="{f(y1)}">{stops}</linearGradient></defs>'
            f'<rect width="108" height="108" fill="{BACKGROUND}"/>'
            f'<circle cx="54" cy="54" r="33" fill="none" stroke="#ffffff22" stroke-dasharray="1 1"/>'
            f'<g fill="none" stroke="url(#g)" stroke-width="{f(STROKE)}" stroke-linecap="round"'
            f' stroke-linejoin="round">{paths}</g></svg>')


res = pathlib.Path(sys.argv[1])
(res / "ic_launcher_foreground.xml").write_text(vector(
    "Logo d'Ongaku : 音楽 dans un disque, en dégradé rose-orangé. Généré par tools/logo.py,"
    " dans la zone sûre de 66 dp.",
    [path(" ".join(g)) for g in GROUPS], aapt=True), encoding="utf-8", newline="\r\n")
(res / "ic_launcher_background.xml").write_text(background(), encoding="utf-8", newline="\r\n")
(res / "ic_launcher_monochrome.xml").write_text(vector(
    "Icône à thème : les traits du logo seuls, teintés par le système. Généré par tools/logo.py.",
    [path(" ".join(g), MONO) for g in GROUPS], aapt=False), encoding="utf-8", newline="\r\n")
if len(sys.argv) > 2:
    pathlib.Path(sys.argv[2]).write_text(preview(), encoding="utf-8")
