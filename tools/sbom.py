"""Writes the CycloneDX SBOM of the libraries shipped in Ongaku's APK.

The components are the locked releaseRuntimeClasspath of app/gradle.lockfile; each one carries the
SHA-256 of its .aar or .jar from gradle/verification-metadata.xml, the hash Gradle checks at build.
A Kotlin Multiplatform umbrella module or a BOM has no binary (only Gradle metadata): it is listed
without a hash. No Gradle plugin or extra dependency is needed.

Usage: python tools/sbom.py --version 0.2.0 --out ongaku-0.2.0.cdx.json
Exits with an error if a locked component is missing from the verification metadata, or if the
lockfile has no release component.
"""
import argparse, json, pathlib, sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
CONFIGURATION = "releaseRuntimeClasspath"
NS = {"v": "https://schema.gradle.org/dependency-verification"}


def locked_components(lockfile_text, configuration=CONFIGURATION):
    """(group, name, version) of every line of the lockfile used by the configuration, sorted."""
    out = set()
    for line in lockfile_text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        coordinates, configurations = line.split("=", 1)
        if configuration not in configurations.split(","):
            continue
        parts = coordinates.split(":")
        if len(parts) == 3:
            out.add(tuple(parts))
    return sorted(out)


def binary_hashes(metadata_text):
    """SHA-256 of the binaries (.aar, .jar) of each (group, name, version) of verification-metadata.xml,
    sorted by file name; an empty list for a component known only by its metadata."""
    root = ET.fromstring(metadata_text)
    out = {}
    for component in root.iterfind("v:components/v:component", NS):
        key = (component.get("group"), component.get("name"), component.get("version"))
        hashes = out.setdefault(key, [])
        for artifact in sorted(component.iterfind("v:artifact", NS), key=lambda a: a.get("name")):
            name = artifact.get("name")
            sha = artifact.find("v:sha256", NS)
            if sha is None or not name.endswith((".aar", ".jar")) or name.endswith(("-sources.jar", "-javadoc.jar")):
                continue
            hashes.append(sha.get("value"))
    return out


def purl(group, name, version):
    return f"pkg:maven/{group}/{name}@{version}"


def bom(app_version, components, hashes):
    missing = [c for c in components if c not in hashes]
    if missing:
        raise ValueError("absent de verification-metadata.xml : " + ", ".join(":".join(c) for c in missing))
    return {
        "bomFormat": "CycloneDX",
        "specVersion": "1.6",
        "version": 1,
        "metadata": {
            "tools": {"components": [{"type": "application", "name": "tools/sbom.py"}]},
            "component": {
                "type": "application",
                "bom-ref": "ongaku",
                "name": "Ongaku",
                "version": app_version,
                "purl": f"pkg:github/mehdiAberkane/ongaku@v{app_version}",
            },
        },
        "components": [
            {
                "type": "library",
                "bom-ref": purl(*c),
                "group": c[0],
                "name": c[1],
                "version": c[2],
                "purl": purl(*c),
                **({"hashes": [{"alg": "SHA-256", "content": h} for h in hashes[c]]} if hashes[c] else {}),
            }
            for c in components
        ],
        "dependencies": [{"ref": "ongaku", "dependsOn": [purl(*c) for c in components]}],
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--version", required=True, help="Ongaku version (app/version.properties)")
    parser.add_argument("--out", required=True)
    parser.add_argument("--lockfile", default=str(ROOT / "app/gradle.lockfile"))
    parser.add_argument("--metadata", default=str(ROOT / "gradle/verification-metadata.xml"))
    args = parser.parse_args()

    components = locked_components(pathlib.Path(args.lockfile).read_text(encoding="utf-8"))
    if not components:
        print(f"Aucun composant {CONFIGURATION} dans {args.lockfile}.", file=sys.stderr)
        return 1
    hashes = binary_hashes(pathlib.Path(args.metadata).read_text(encoding="utf-8"))
    try:
        document = bom(args.version, components, hashes)
    except ValueError as error:
        print(f"SBOM incomplet, {error}", file=sys.stderr)
        return 1
    pathlib.Path(args.out).write_text(json.dumps(document, indent=2) + "\n", encoding="utf-8", newline="\n")
    binaries = sum(1 for c in components if hashes[c])
    print(f"{args.out} : {len(components)} composants, dont {binaries} avec leur empreinte")
    return 0


if __name__ == "__main__":
    sys.exit(main())
