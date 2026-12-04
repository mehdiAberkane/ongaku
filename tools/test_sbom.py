"""Tests of tools/sbom.py. Run: python -m unittest discover -s tools -p "test_*.py" """
import unittest

import sbom

LOCKFILE = """# This is a Gradle generated file for dependency locking.
androidx.compose.ui:ui-android:1.12.1=debugRuntimeClasspath,releaseRuntimeClasspath
androidx.compose.ui:ui:1.12.1=debugRuntimeClasspath,releaseRuntimeClasspath
com.google.guava:guava:33.7.2-android=releaseRuntimeClasspath
junit:junit:4.13.2=debugUnitTestRuntimeClasspath
empty=
"""

METADATA = """<?xml version="1.0" encoding="UTF-8"?>
<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
   <components>
      <component group="androidx.compose.ui" name="ui" version="1.12.1">
         <artifact name="ui-1.12.1.module"><sha256 value="m1"/></artifact>
      </component>
      <component group="androidx.compose.ui" name="ui-android" version="1.12.1">
         <artifact name="ui-android-1.12.1.module"><sha256 value="m2"/></artifact>
         <artifact name="ui.aar"><sha256 value="aar"/></artifact>
      </component>
      <component group="com.google.guava" name="guava" version="33.7.2-android">
         <artifact name="guava-33.7.2-android-sources.jar"><sha256 value="src"/></artifact>
         <artifact name="guava-33.7.2-android.jar"><sha256 value="jar"/></artifact>
      </component>
   </components>
</verification-metadata>
"""


class SbomTest(unittest.TestCase):
    def test_only_the_release_runtime_classpath_is_listed(self):
        self.assertEqual(
            [
                ("androidx.compose.ui", "ui", "1.12.1"),
                ("androidx.compose.ui", "ui-android", "1.12.1"),
                ("com.google.guava", "guava", "33.7.2-android"),
            ],
            sbom.locked_components(LOCKFILE),
        )

    def test_hashes_are_those_of_the_binaries(self):
        hashes = sbom.binary_hashes(METADATA)
        self.assertEqual(["aar"], hashes[("androidx.compose.ui", "ui-android", "1.12.1")])
        self.assertEqual(["jar"], hashes[("com.google.guava", "guava", "33.7.2-android")])
        # Module multiplateforme : seulement des métadonnées, pas de binaire.
        self.assertEqual([], hashes[("androidx.compose.ui", "ui", "1.12.1")])

    def test_cyclonedx_document(self):
        components = sbom.locked_components(LOCKFILE)
        document = sbom.bom("0.2.0", components, sbom.binary_hashes(METADATA))
        self.assertEqual(("CycloneDX", "1.6"), (document["bomFormat"], document["specVersion"]))
        self.assertEqual("0.2.0", document["metadata"]["component"]["version"])
        guava = next(c for c in document["components"] if c["name"] == "guava")
        self.assertEqual("pkg:maven/com.google.guava/guava@33.7.2-android", guava["purl"])
        self.assertEqual([{"alg": "SHA-256", "content": "jar"}], guava["hashes"])
        umbrella = next(c for c in document["components"] if c["name"] == "ui")
        self.assertNotIn("hashes", umbrella)
        self.assertEqual(3, len(document["dependencies"][0]["dependsOn"]))

    def test_a_component_missing_from_the_metadata_is_an_error(self):
        components = sbom.locked_components(LOCKFILE + "org.example:absent:1.0=releaseRuntimeClasspath\n")
        with self.assertRaises(ValueError):
            sbom.bom("0.2.0", components, sbom.binary_hashes(METADATA))


if __name__ == "__main__":
    unittest.main()
