// Les deux plugins viennent de Google (Android) et de Maven Central (Kotlin) : pas de portail Gradle.
// Quand Maven Central refusait une requête, Gradle se rabattait sur le portail, qui sert un autre POM
// pour le plugin Compose de Kotlin : la vérification des empreintes échouait (ONG-78).
// Miroir exact de Maven Central tenu par Google, en secours seulement : Maven Central répond parfois
// « introuvable » (404) aux runners GitHub pour un fichier qui existe, et Gradle passe alors au
// dépôt suivant (ONG-79). Mêmes octets, donc mêmes empreintes dans gradle/verification-metadata.xml.
// L'adresse est écrite deux fois : pluginManagement doit être la première instruction du fichier.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
    }
}

rootProject.name = "Ongaku"
include(":app")
