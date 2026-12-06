plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Contrôle du formatage du Kotlin (ONG-72), par ktlint : le jar autonome de Maven Central, que Gradle
// vérifie par empreinte comme le reste (gradle/verification-metadata.xml). Réglages : .editorconfig.
//   ./gradlew ktlintCheck    signale le code mal formaté (la CI le lance)
//   ./gradlew ktlintFormat   le corrige
val ktlint: Configuration by configurations.creating { isTransitive = false }

dependencies {
    ktlint(variantOf(libs.ktlint.cli) { classifier("all") })
}

val ktlintFiles = listOf("app/src/**/*.kt", "*.kts", "app/*.kts", "!**/build/**")

tasks.register<JavaExec>("ktlintCheck") {
    group = "verification"
    description = "Vérifie le formatage du code Kotlin avec ktlint."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(ktlintFiles)
}

tasks.register<JavaExec>("ktlintFormat") {
    group = "formatting"
    description = "Corrige le formatage du code Kotlin avec ktlint."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(listOf("--format") + ktlintFiles)
}
