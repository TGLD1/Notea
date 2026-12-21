package com.fastek.notea.enseignant.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.fastek.notea.NoteaApplication
import com.fastek.notea.cloud.GoogleConnexion
import com.fastek.notea.cloud.NtApiException
import com.fastek.notea.cloud.NtConfig
import com.fastek.notea.diagnostic.Journal
import com.fastek.notea.enseignant.data.backup.SauvegardeEnseignant
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private fun Context.trouverActivite(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun messageErreur(e: Throwable): String = when (e) {
    is GetCredentialCancellationException -> "Connexion annulée."
    is NoCredentialException -> "Aucun compte Google n'est disponible sur cet appareil. Ajoute-en un dans les réglages d'Android."
    is GetCredentialException -> "Connexion Google impossible : ${e.message ?: "erreur inconnue"}"
    is ApiException -> "Autorisation Google refusée ou impossible (code ${e.statusCode})."
    is NtApiException -> e.message.orEmpty()
    else -> "Action impossible : ${e.message ?: e.javaClass.simpleName}"
}

/** Compte Google : connexion, sauvegarde et restauration des données dans le Drive de l'utilisateur. */
@Composable
fun CompteScreen(app: NoteaApplication, onRetour: () -> Unit) {
    val contexte = LocalContext.current
    val activite = remember(contexte) { contexte.trouverActivite() }
    val session = app.ntSession
    val api = app.ntApi
    val scope = rememberCoroutineScope()

    var connecte by remember { mutableStateOf(session.connecte) }
    var occupe by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var erreur by remember { mutableStateOf(false) }
    var derniere by remember { mutableStateOf(session.derniereSauvegarde) }
    var attente by remember { mutableStateOf<CompletableDeferred<Intent?>?>(null) }
    var aRestaurer by remember { mutableStateOf<Pair<String, SauvegardeEnseignant.Resume>?>(null) }
    var suppression by remember { mutableStateOf(false) }

    val lanceur = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { resultat ->
        attente?.complete(resultat.data)
    }

    fun signaler(texte: String?, enErreur: Boolean = false) {
        message = texte
        erreur = enErreur
    }

    /** Exécute une action réseau avec l'indicateur d'attente et le message d'erreur. */
    fun agir(nom: String, travail: suspend () -> Unit) {
        if (occupe) return
        scope.launch {
            occupe = true
            signaler(null)
            try {
                travail()
                Journal.ok(nom)
            } catch (e: Exception) {
                Journal.erreur(nom, e)
                signaler(messageErreur(e), enErreur = true)
            } finally {
                occupe = false
            }
        }
    }

    suspend fun obtenirCode(a: Activity, forcer: Boolean): String? {
        val autorisation = GoogleConnexion.autoriser(a, forcer)
        val consentement = autorisation.consentement ?: return autorisation.codeServeur
        val reponse = CompletableDeferred<Intent?>()
        attente = reponse
        lanceur.launch(IntentSenderRequest.Builder(consentement).build())
        return GoogleConnexion.codeDepuisConsentement(a, reponse.await())
    }

    fun seConnecter() {
        val a = activite ?: return
        agir("compte.connexion") {
            val jetonIdentite = GoogleConnexion.jetonIdentite(a)
            var ouverte = false
            for (essai in 0..1) {
                val code = obtenirCode(a, forcer = essai == 1)
                try {
                    api.connecter(jetonIdentite, code)
                    ouverte = true
                    break
                } catch (e: NtApiException) {
                    // Aucun accès durable au Drive n'est enregistré : on redemande le consentement une fois.
                    if (e.code != "consent_required" || essai == 1) throw e
                }
            }
            connecte = ouverte && session.connecte
            if (connecte) signaler("Connecté : ${session.email}")
        }
    }

    fun sauvegarder() = agir("compte.sauvegarde") {
        api.envoyerSauvegarde(app.sauvegardeEnseignant.exporter())
        derniere = session.derniereSauvegarde
        signaler("Sauvegarde enregistrée dans ton Drive.")
    }

    fun preparerRestauration() = agir("compte.restauration.lecture") {
        val contenu = api.lireSauvegarde()
        if (contenu == null) {
            signaler("Aucune sauvegarde dans ton Drive pour l'instant.", enErreur = true)
        } else {
            val resume = app.sauvegardeEnseignant.resumer(contenu)
            if (resume == null) signaler("La sauvegarde du Drive est illisible.", enErreur = true)
            else aRestaurer = contenu to resume
        }
    }

    EcranAvecEntete("Compte et synchronisation", onRetour, sousTitre = "Sauvegarde dans ton Google Drive") {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Tes données sont enregistrées dans un dossier caché de ton propre Google Drive, que seule NoteaTrick peut lire. " +
                    "FASTEK n'en garde aucune copie : son service ne fait que transmettre.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!NtConfig.configure) {
                Text(
                    "La synchronisation n'est pas encore activée dans cette version de l'application.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error
                )
            } else if (!connecte) {
                BoutonPlein(
                    if (occupe) "Connexion en cours…" else "Se connecter avec Google",
                    { seConnecter() }, Modifier.fillMaxWidth(), enabled = !occupe && activite != null
                )
            } else {
                CarteDouce(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(session.nom.ifBlank { "Compte Google" }, style = MaterialTheme.typography.titleSmall)
                        Text(session.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (derniere > 0L) "Dernière sauvegarde : " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(derniere))
                            else "Aucune sauvegarde envoyée depuis cet appareil.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                BoutonPlein(if (occupe) "Un instant…" else "Sauvegarder maintenant", { sauvegarder() }, Modifier.fillMaxWidth(), enabled = !occupe)
                BoutonContour("Restaurer depuis mon Drive", { preparerRestauration() }, Modifier.fillMaxWidth(), enabled = !occupe)
                BoutonContour(
                    "Se déconnecter",
                    { agir("compte.deconnexion") { api.deconnecter(); connecte = false; signaler("Déconnecté. FASTEK n'a plus accès à ton Drive.") } },
                    Modifier.fillMaxWidth(), enabled = !occupe
                )
                TextButton(onClick = { suppression = true }, enabled = !occupe) {
                    Text("Supprimer mon compte de synchronisation", color = MaterialTheme.colorScheme.error)
                }
            }
            message?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyMedium,
                    color = if (erreur) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    aRestaurer?.let { (contenu, resume) ->
        Dialogue(
            titre = "Remplacer les données de cet appareil ?",
            onFermer = { aRestaurer = null },
            confirmer = {
                TextButton(onClick = {
                    aRestaurer = null
                    agir("compte.restauration") {
                        val resultat = restaurerEnseignantDepuisTexte(contexte, app.sauvegardeEnseignant, contenu)
                        if (resultat == null) signaler("Données restaurées depuis ton Drive.") else signaler(resultat, enErreur = true)
                    }
                }) { Text("Restaurer", color = MaterialTheme.colorScheme.error) }
            },
            annuler = { TextButton(onClick = { aRestaurer = null }) { Text("Annuler") } }
        ) {
            Text(
                "La sauvegarde de ton Drive contient ${resume.classes} classe(s), ${resume.eleves} élève(s) et ${resume.notes} note(s) " +
                    "(${resume.matiere}, ${resume.anneeScolaire}). Tout ce qui se trouve sur cet appareil sera remplacé.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    if (suppression) {
        Dialogue(
            titre = "Supprimer ton compte de synchronisation ?",
            onFermer = { suppression = false },
            confirmer = {
                TextButton(onClick = {
                    suppression = false
                    agir("compte.suppression") {
                        api.supprimerCompte()
                        connecte = false
                        signaler("Compte supprimé. Tes données restent sur cet appareil et dans ton Drive.")
                    }
                }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
            },
            annuler = { TextButton(onClick = { suppression = false }) { Text("Annuler") } }
        ) {
            Text(
                "FASTEK oublie ton compte et perd l'accès à ton Drive. Tes données restent sur cet appareil. " +
                    "Le dossier caché de ton Drive n'est pas effacé : tu peux le retirer dans les réglages de Google Drive.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
