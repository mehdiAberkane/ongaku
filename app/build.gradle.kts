import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    jacoco
}

// Clé de signature gardée hors du dépôt : voir le README. Sans ce fichier, la version de
// publication est produite non signée et la version de débogage garde la clé de débogage.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}
val hasReleaseKey = keystoreProperties.getProperty("storeFile") != null

// Numéro de version : app/version.properties, augmenté à chaque publication. Le job de publication
// refuse un tag qui ne lui correspond pas. versionCode en découle : 1.2.3 donne 10203.
val appVersionName: String = Properties().apply {
    rootProject.file("app/version.properties").inputStream().use(::load)
}.getProperty("versionName")
val appVersionCode: Int = appVersionName.split('.').map(String::toInt).let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "version $appVersionName : mineure et correctif < 100" }
    major * 10_000 + minor * 100 + patch
}

// Adresse de l'API des releases. Seule la version de débogage peut la remplacer, pour les essais
// sur l'émulateur avec un faux serveur : ./gradlew assembleDebug -PupdateApi=http://10.0.2.2:8000
val releaseApi = "https://api.github.com/repos/mehdiAberkane/ongaku/releases/latest"
val debugUpdateApi = (findProperty("updateApi") as String?) ?: releaseApi

android {
    namespace = "fr.devsecopsforce.ongaku"
    // Compose 1.13 demande le SDK 37.1 au moins ; targetSdk ne change pas.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "fr.devsecopsforce.ongaku"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "UPDATE_API", "\"$releaseApi\"")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            buildConfigField("String", "UPDATE_API", "\"$debugUpdateApi\"")
            // Couverture des tests unitaires (JaCoCo) : createDebugUnitTestCoverageReport.
            enableUnitTestCoverage = true
            // Même clé que la publication : on passe de l'une à l'autre sur le téléphone sans
            // désinstaller, donc sans perdre les listes et les réglages.
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    // Tout avertissement bloque la CI ; exceptions dans app/lint.xml (contrôles liés à la date).
    lint {
        warningsAsErrors = true
        abortOnError = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Versions exactes des bibliothèques livrées dans l'application, notées dans app/gradle.lockfile :
// une version qui change sans qu'on l'ait voulu fait échouer la compilation, et la CI y cherche les
// vulnérabilités connues. Après un changement de dépendance : ./gradlew :app:dependencies --write-locks
// Image d'Android de Robolectric : téléchargée par Gradle (verrouillée, vérifiée par empreinte, mise en
// cache par la CI) et non par Robolectric pendant les tests, qui tournent hors ligne.
val robolectricAndroid: Configuration by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}

configurations.matching {
    it.name == "debugRuntimeClasspath" || it.name == "releaseRuntimeClasspath" || it.name == "robolectricAndroid"
}.configureEach { resolutionStrategy.activateDependencyLocking() }
// Robolectric charge les classes de l'application par son propre chargeur, sans emplacement :
// sans ce réglage, JaCoCo ne compte pas ce que ses tests couvrent.
tasks.withType<Test>().configureEach {
    // Robolectric ne télécharge rien : il prend l'image dans le dossier où Gradle l'a mise. Une image
    // manquante fait échouer les tests avec son nom, au lieu d'aller la chercher sur le réseau.
    inputs.files(robolectricAndroid).withPropertyName("robolectricAndroid").withNormalizer(ClasspathNormalizer::class)
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf(
                "-Drobolectric.offline=true",
                "-Drobolectric.dependency.dir=${robolectricAndroid.singleFile.parentFile.absolutePath}",
            )
        },
    )
    extensions.findByType<JacocoTaskExtension>()?.apply {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.androidx.exifinterface)

    constraints {
        // Media3 tire Guava 33.3.1, touchée par GHSA-xxph-c9ww-hj94 (désérialisation Java) : corrigée en 33.7.2.
        implementation(libs.guava) { because("GHSA-xxph-c9ww-hj94") }
    }

    testImplementation(libs.junit)
    // Classes Android (Uri, org.json, Context) dans les tests qui tournent sur l'ordinateur.
    testImplementation(libs.robolectric)
    robolectricAndroid(libs.robolectric.android.all)
}
