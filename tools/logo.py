"""Generates Ongaku's adaptive icon: the kanji 音 (sound) on a plain blue disc, on a white background.

Usage: python tools/logo.py app/src/main/res/drawable
"""
import sys, pathlib

NL = chr(10)
WHITE, BLUE, INK = "#FFFFFFFF", "#FF1E40AF", "#FF111418"
CX, CY, R = 54.0, 50.5, 26.0
STROKE = 3.4


def f(v):
    return ("%.2f" % v).rstrip("0").rstrip(".")


def circle(cx, cy, r):
    return f"M{f(cx - r)},{f(cy)} a{f(r)},{f(r)} 0 1,0 {f(2 * r)},0 a{f(r)},{f(r)} 0 1,0 {f(-2 * r)},0 Z"


def fill(d, color):
    return f'    <path android:fillColor="{color}" android:pathData="{d}" />'


def stroke(d, color, width):
    return (f'    <path android:strokeColor="{color}" android:strokeWidth="{f(width)}"'
            f' android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}" />')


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


def foreground():
    return [fill(circle(CX, CY, R), BLUE)] + [stroke(d, INK, STROKE) for d in KANJI]


def monochrome():
    # Themed icons use only the shape: the kanji, tinted by the system.
    return [stroke(d, INK, STROKE) for d in KANJI]


def vector(comment, body):
    head = ['<?xml version="1.0" encoding="utf-8"?>', f"<!-- {comment} -->",
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
            '    android:width="108dp"', '    android:height="108dp"',
            '    android:viewportWidth="108"', '    android:viewportHeight="108">']
    return NL.join(head + body + ["</vector>", ""])


def background():
    return NL.join([
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Fond blanc, comme les autres icônes du téléphone. Généré par tools/logo.py. -->",
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">',
        f'    <solid android:color="#{WHITE[3:]}" />',
        "</shape>",
        "",
    ])


res = pathlib.Path(sys.argv[1])
(res / "ic_launcher_foreground.xml").write_text(vector(
    "Logo d'Ongaku : le kanji « son » en noir sur un disque bleu nuit. Généré par tools/logo.py, dans la zone sûre de 66 dp.",
    foreground()), encoding="utf-8", newline="\r\n")
(res / "ic_launcher_background.xml").write_text(background(), encoding="utf-8", newline="\r\n")
(res / "ic_launcher_monochrome.xml").write_text(vector(
    "Icône à thème : la forme du kanji seule, teintée par le système.", monochrome()),
    encoding="utf-8", newline="\r\n")
