package fr.devsecopsforce.ongaku.playback

/**
 * Qui peut se connecter à la session de lecture : Ongaku lui-même (écran, widgets, lecture
 * automatique, notification), les contrôleurs de confiance pour Android, c'est-à-dire l'interface
 * du système (notification, écran de verrouillage, reprise), le Bluetooth et les applications
 * autorisées à lire les notifications (souvent celles des montres connectées), et la voiture :
 * Android Auto et l'Assistant Google, à condition d'être installés avec le système. Les autres
 * applications ne peuvent ni piloter la lecture ni lire le titre en cours et la file.
 */
object SessionAccess {
    /**
     * Android Auto (et son outil de bureau, qui passe par lui) et l'Assistant, pour les demandes
     * vocales. Le nom seul ne prouve rien : une application installée à part pourrait le prendre sur
     * un téléphone qui n'a pas la vraie ; seules les applications système sont acceptées.
     */
    val CAR_PACKAGES = setOf(
        "com.google.android.projection.gearhead",
        "com.google.android.googlequicksearchbox",
    )

    fun allowed(controllerPackage: String, ownPackage: String, trusted: Boolean, systemApp: Boolean = false): Boolean =
        trusted || controllerPackage == ownPackage || (controllerPackage in CAR_PACKAGES && systemApp)

    /**
     * Nom générique sous lequel Media3 demande la session quand une application se lie par
     * l'ancienne interface de navigation (Android Auto) : le vrai demandeur n'est connu qu'ensuite,
     * et c'est lui que [allowed] juge alors (voir ResumptionCallback.onConnect).
     */
    const val LEGACY_BINDING = "android.media.session.MediaController"

    /**
     * Seul Ongaku peut donner directement l'adresse des fichiers à lire. Les autres contrôleurs
     * acceptés (système, voiture, Assistant) ne désignent que des éléments de la bibliothèque, par
     * leur identifiant ou une demande vocale : ils ne peuvent pas faire lire une adresse quelconque.
     */
    fun mayProvideAddresses(controllerPackage: String, ownPackage: String): Boolean = controllerPackage == ownPackage

    /** Liaison au service : la règle complète, sauf pour la liaison par l'ancienne interface. */
    fun bindingAllowed(controllerPackage: String, ownPackage: String, trusted: Boolean, systemApp: Boolean = false): Boolean =
        controllerPackage == LEGACY_BINDING || allowed(controllerPackage, ownPackage, trusted, systemApp)
}
