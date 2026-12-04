"""Summarizes the JaCoCo report of the unit tests and fails below a minimum line coverage.

Usage: python tools/coverage.py app/build/reports/coverage/test/debug/report.xml [--min 30]
Writes a Markdown table to $GITHUB_STEP_SUMMARY when it is set (GitHub Actions job page).
"""
import argparse, os, sys
import xml.etree.ElementTree as ET

LABELS = {"LINE": "Lignes", "BRANCH": "Branches", "METHOD": "Méthodes", "CLASS": "Classes"}


def counters(element):
    out = {}
    for counter in element.findall("counter"):
        missed, covered = int(counter.get("missed")), int(counter.get("covered"))
        out[counter.get("type")] = (covered, missed + covered)
    return out


def percent(pair):
    covered, total = pair
    return 100.0 * covered / total if total else 100.0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("report")
    parser.add_argument("--min", type=float, default=0.0, help="minimum line coverage, in percent")
    args = parser.parse_args()

    root = ET.parse(args.report).getroot()
    total = counters(root)
    lines = ["## Couverture des tests unitaires", "", "| Mesure | Couvert | Total | % |", "|---|---:|---:|---:|"]
    for key, label in LABELS.items():
        if key in total:
            covered, all_ = total[key]
            lines.append(f"| {label} | {covered} | {all_} | {percent(total[key]):.1f} |")
    lines += ["", "| Paquet | Lignes % |", "|---|---:|"]
    for package in sorted(root.findall("package"), key=lambda p: p.get("name")):
        line = counters(package).get("LINE")
        if line:
            lines.append(f"| `{package.get('name').replace('/', '.')}` | {percent(line):.1f} |")
    text = "\n".join(lines) + "\n"
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write(text)

    line_percent = percent(total["LINE"])
    if line_percent < args.min:
        print(f"Couverture des lignes {line_percent:.1f} % sous le minimum de {args.min:.1f} %.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
