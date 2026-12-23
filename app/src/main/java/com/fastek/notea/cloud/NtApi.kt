package com.fastek.notea.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Une erreur du service : [code] est le code technique (« consent_required », « version_conflict »…). */
class NtApiException(val code: String, val statut: Int, message: String) : Exception(message)

data class NtUtilisateur(val id: String, val email: String, val nom: String)

/** Client du service de synchronisation NoteaTrick. Le contenu ne fait que transiter : il vit dans le Drive de l'utilisateur. */
class NtApi(private val session: NtSession) {

    private class Reponse(val statut: Int, val corps: String)

    /** Ouvre la session à partir du jeton d'identité Google et, si disponible, du code d'autorisation du Drive. */
    suspend fun connecter(jetonIdentite: String, codeServeur: String?): NtUtilisateur {
        val corps = JSONObject()
            .put("id_token", jetonIdentite)
            .put("server_auth_code", codeServeur ?: JSONObject.NULL)
            .toString()
        val reponse = appeler("POST", "/api/v1/nt/auth/google", corps, authentifie = false)
        val json = JSONObject(reponse.corps)
        val u = json.getJSONObject("user")
        val utilisateur = NtUtilisateur(u.getString("id"), u.optString("email"), u.optString("name"))
        session.ouvrir(
            json.getString("session_token"), json.getLong("expires_at"),
            utilisateur.id, utilisateur.email, utilisateur.nom
        )
        return utilisateur
    }

    /** Ferme la session et retire à FASTEK l'accès au Drive. La session locale est effacée même sans réseau. */
    suspend fun deconnecter() {
        try {
            appeler("POST", "/api/v1/nt/auth/logout", null)
        } catch (e: NtApiException) {
            // Hors ligne ou session expirée : on efface quand même la session locale.
        } finally {
            session.effacer()
        }
    }

    /** Supprime le compte de synchronisation : accès au Drive, appartenances et classes dont l'utilisateur est le dernier membre. */
    suspend fun supprimerCompte() {
        appeler("DELETE", "/api/v1/nt/account", null)
        session.effacer()
    }

    /** Enregistre la sauvegarde complète dans le Drive de l'utilisateur. */
    suspend fun envoyerSauvegarde(contenu: String) {
        appeler("PUT", "/api/v1/nt/files/backup.json", contenu)
        session.derniereSauvegarde = System.currentTimeMillis()
    }

    /** Lit la sauvegarde du Drive de l'utilisateur, ou null s'il n'y en a pas. */
    suspend fun lireSauvegarde(): String? = try {
        appeler("GET", "/api/v1/nt/files/backup.json", null).corps
    } catch (e: NtApiException) {
        if (e.code == "not_found") null else throw e
    }

    private suspend fun appeler(methode: String, chemin: String, corps: String?, authentifie: Boolean = true): Reponse =
        withContext(Dispatchers.IO) {
            if (!NtConfig.configure) {
                throw NtApiException("not_configured", 0, "La synchronisation n'est pas encore configurée dans cette version.")
            }
            val jeton = session.jeton()
            if (authentifie && jeton == null) {
                throw NtApiException("unauthorized", 401, "Connecte-toi d'abord avec ton compte Google.")
            }
            val connexion = URL(NtConfig.URL_BACKEND + chemin).openConnection() as HttpURLConnection
            try {
                connexion.requestMethod = methode
                connexion.connectTimeout = 20_000
                connexion.readTimeout = 60_000
                connexion.setRequestProperty("Accept", "application/json")
                if (authentifie && jeton != null) connexion.setRequestProperty("Authorization", "Bearer $jeton")
                if (corps != null) {
                    connexion.doOutput = true
                    connexion.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connexion.outputStream.use { it.write(corps.toByteArray(Charsets.UTF_8)) }
                }
                val statut = connexion.responseCode
                val flux = if (statut in 200..299) connexion.inputStream else connexion.errorStream
                val texte = flux?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (statut in 200..299) return@withContext Reponse(statut, texte)

                val json = try {
                    JSONObject(texte)
                } catch (e: Exception) {
                    null
                }
                val code = json?.optString("error").orEmpty().ifEmpty { "http_$statut" }
                val message = json?.optString("message").orEmpty().ifEmpty { "Erreur $statut du service." }
                if (statut == 401 && authentifie) session.effacer()
                throw NtApiException(code, statut, message)
            } catch (e: IOException) {
                throw NtApiException("network", 0, "Pas de connexion internet, ou service injoignable.")
            } finally {
                connexion.disconnect()
            }
        }
}
