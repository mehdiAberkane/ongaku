// Les deux plugins viennent de Google (Android) et de Maven Central (Kotlin) : pas de portail Gradle.
// Quand Maven Central refusait une requête, Gradle se rabattait sur le portail, qui sert un autre POM
// pour le plugin Compose de Kotlin : la vérification des empreintes échouait (ONG-78).
pluginManagement {
    repositories {
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Ongaku"
include(":app")
