package com.fastek.notea.cloud

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Connexion avec un compte Google en deux temps :
 *  1. le jeton d'identité (qui est connecté ?) ;
 *  2. l'autorisation d'accès au dossier caché de NoteaTrick dans le Drive, sous forme d'un code que le service échange.
 */
object GoogleConnexion {

    /** Le résultat de la demande d'autorisation : soit le code, soit une fenêtre de consentement à afficher. */
    class Autorisation(val codeServeur: String?, val consentement: PendingIntent?)

    /** Affiche la sélection du compte Google et renvoie le jeton d'identité. */
    suspend fun jetonIdentite(activite: Activity): String {
        val gestionnaire = CredentialManager.create(activite)
        val option = GetSignInWithGoogleOption.Builder(NtConfig.CLIENT_WEB_ID).build()
        val requete = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val reponse = gestionnaire.getCredential(activite, requete)
        val identifiant = reponse.credential
        if (identifiant is CustomCredential && identifiant.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(identifiant.data).idToken
        }
        throw IllegalStateException("Type d'identifiant inattendu.")
    }

    /**
     * Demande l'accès au dossier caché du Drive. [forcerCode] redemande le consentement pour obtenir un nouveau
     * jeton de longue durée (nécessaire après une réinstallation ou une révocation).
     */
    suspend fun autoriser(activite: Activity, forcerCode: Boolean): Autorisation {
        val demande = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(NtConfig.SCOPE_DRIVE)))
            .requestOfflineAccess(NtConfig.CLIENT_WEB_ID, forcerCode)
            .build()
        val resultat = Identity.getAuthorizationClient(activite).authorize(demande).attendre()
        return Autorisation(resultat.serverAuthCode, if (resultat.hasResolution()) resultat.pendingIntent else null)
    }

    /** Le code d'autorisation obtenu après la fenêtre de consentement. */
    fun codeDepuisConsentement(activite: Activity, donnees: Intent?): String? {
        if (donnees == null) return null
        return Identity.getAuthorizationClient(activite).getAuthorizationResultFromIntent(donnees).serverAuthCode
    }

    private suspend fun <T> Task<T>.attendre(): T = suspendCancellableCoroutine { suite ->
        addOnSuccessListener { suite.resume(it) }
        addOnFailureListener { suite.resumeWithException(it) }
    }
}
