package com.fastek.notea.cloud

/** Réglages de la synchronisation avec le service NoteaTrick et le compte Google. */
object NtConfig {
    /** Adresse du service de synchronisation, sans « / » final. */
    const val URL_BACKEND = "https://REMPLACER.workers.dev"

    /** Identifiant client OAuth de type « Application Web » de la console Google Cloud. */
    const val CLIENT_WEB_ID = "REMPLACER.apps.googleusercontent.com"

    /** Accès demandé : le dossier caché de NoteaTrick dans le Google Drive de l'utilisateur, et rien d'autre. */
    const val SCOPE_DRIVE = "https://www.googleapis.com/auth/drive.appdata"

    /** Faux tant que l'adresse du service et l'identifiant Google n'ont pas été renseignés ci-dessus. */
    val configure: Boolean
        get() = !URL_BACKEND.contains("REMPLACER") && !CLIENT_WEB_ID.contains("REMPLACER")
}
