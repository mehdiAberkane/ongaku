"""Generates Ongaku's adaptive icon: a dripping green disc with the kanji 音 (sound).

Usage: python tools/logo.py app/src/main/res/drawable
"""
import sys, pathlib

NL = chr(10)
GREEN, DARK, BLACK, WHITE = "#FF44E07A", "#FF1E9D50", "#FF0B0B0B", "#FFFFFFFF"
CX, CY, R = 54.0, 51.0, 26.0
STROKE = 3.4


def f(v):
    return ("%.2f" % v).rstrip("0").rstrip(".")


def circle(cx, cy, r):
    return f"M{f(cx - r)},{f(cy)} a{f(r)},{f(r)} 0 1,0 {f(2 * r)},0 a{f(r)},{f(r)} 0 1,0 {f(-2 * r)},0 Z"


def fill(d, color, alpha=None):
    a = f' android:fillAlpha="{alpha}"' if alpha else ""
    return f'    <path android:fillColor="{color}"{a} android:pathData="{d}" />'


def stroke(d, color, width, alpha=None):
    a = f' android:strokeAlpha="{alpha}"' if alpha else ""
    return (f'    <path android:strokeColor="{color}" android:strokeWidth="{f(width)}"{a}'
            f' android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}" />')


def drip(x, y0, y1, w, r, color):
    rect = f"M{f(x - w / 2)},{f(y0)} L{f(x + w / 2)},{f(y0)} L{f(x + w / 2)},{f(y1)} L{f(x - w / 2)},{f(y1)} Z"
    return [fill(rect, color), fill(circle(x, y1, r), color)]


def line(x0, y0, x1, y1):
    return f"M{f(x0)},{f(y0)} L{f(x1)},{f(y1)}"


# The kanji 音: 立 above 日.
KANJI = [
    line(54, 30.5, 54, 34),        # top dot
    line(43, 38, 65, 38),          # short horizontal
    line(48.5, 42.5, 50, 46.5),    # left dot
    line(59.5, 42.5, 58, 46.5),    # right dot
    line(38, 50.5, 70, 50.5),      # long horizontal
    "M44,55 L64,55 L64,70 L44,70 Z",  # 日 frame
    line(44, 62.5, 64, 62.5),      # 日 middle
]
# Black ink running from the bottom of 日.
INK_DRIPS = [(59, 69, 77.5, 2.6, 1.9), (49.5, 69, 73, 2.0, 1.4)]


def foreground():
    out = []
    # Disc: a darker rim at the bottom right, then the bright face.
    out.append(fill(circle(CX, CY, R), DARK))
    out.append(fill(circle(CX - 1, CY - 1, R - 1.5), GREEN))
    # Green slime dripping off the disc.
    for x, y0, y1, w, r in [(36, 67, 76, 4, 2.8), (47, 74, 80, 7, 4.2), (61, 74, 79, 7, 4.2),
                            (71, 68, 74, 3.5, 2.5), (31, 55, 64, 3, 2.2), (77, 55, 61, 2.6, 1.9)]:
        out += drip(x, y0, y1, w, r, GREEN)
    # Shine on the disc and on the big drops.
    out.append(stroke("M33,42 A22,22 0 0,1 45,29", WHITE, 1.6, "0.85"))
    out.append(stroke(line(45.6, 81.5, 45.6, 82.3), WHITE, 1.3, "0.85"))
    out.append(stroke(line(59.6, 80.5, 59.6, 81.3), WHITE, 1.3, "0.85"))
    # The kanji, with its ink drips.
    for d in KANJI:
        out.append(stroke(d, BLACK, STROKE))
    for x, y0, y1, w, r in INK_DRIPS:
        out += drip(x, y0, y1, w, r, BLACK)
    # Slime running over the long stroke, and shine on the ink.
    out += drip(61.5, 48, 54, 2.2, 1.6, GREEN)
    out += drip(48.5, 36, 40.5, 2.0, 1.4, GREEN)
    out.append(stroke(line(41, 49.6, 45, 49.6), WHITE, 0.9, "0.8"))
    out.append(stroke(line(58.5, 74.8, 58.5, 76.4), WHITE, 0.8, "0.8"))
    return out


def monochrome():
    # Themed icons use only the shape: the kanji and its drips.
    out = [stroke(d, BLACK, STROKE) for d in KANJI]
    for x, y0, y1, w, r in INK_DRIPS:
        out += drip(x, y0, y1, w, r, BLACK)
    return out


def vector(comment, body):
    head = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} -->",
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
            '    android:width="108dp"', '    android:height="108dp"',
            '    android:viewportWidth="108"', '    android:viewportHeight="108">']
    return NL.join(head + body + ["</vector>", ""])


res = pathlib.Path(sys.argv[1])
(res / "ic_launcher_foreground.xml").write_text(vector(
    "Logo d'Ongaku : le kanji « son » sur un disque vert qui dégouline. Généré, dans la zone sûre de 66 dp.",
    foreground()), encoding="utf-8", newline="\r\n")
(res / "ic_launcher_monochrome.xml").write_text(vector(
    "Icône à thème : la forme du kanji seule, teintée par le système.", monochrome()),
    encoding="utf-8", newline="\r\n")
