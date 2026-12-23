package com.fastek.notea.cloud

import android.content.Context

/** Session de l'utilisateur auprès du service de synchronisation (jeton valable 30 jours). */
class NtSession(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("nt_cloud", Context.MODE_PRIVATE)

    val email: String get() = prefs.getString("email", "").orEmpty()
    val nom: String get() = prefs.getString("nom", "").orEmpty()
    val identifiant: String get() = prefs.getString("id", "").orEmpty()

    /** Date (millisecondes) de la dernière sauvegarde envoyée dans le Drive, 0 si aucune. */
    var derniereSauvegarde: Long
        get() = prefs.getLong("derniere_sauvegarde", 0L)
        set(valeur) {
            prefs.edit().putLong("derniere_sauvegarde", valeur).apply()
        }

    /** Le jeton, s'il existe et n'est pas expiré. */
    fun jeton(): String? {
        val jeton = prefs.getString("jeton", null) ?: return null
        val expiration = prefs.getLong("expiration", 0L)
        return if (expiration * 1000 > System.currentTimeMillis()) jeton else null
    }

    val connecte: Boolean get() = jeton() != null

    fun ouvrir(jeton: String, expiration: Long, identifiant: String, email: String, nom: String) {
        prefs.edit()
            .putString("jeton", jeton)
            .putLong("expiration", expiration)
            .putString("id", identifiant)
            .putString("email", email)
            .putString("nom", nom)
            .apply()
    }

    fun effacer() {
        prefs.edit().clear().apply()
    }
}
