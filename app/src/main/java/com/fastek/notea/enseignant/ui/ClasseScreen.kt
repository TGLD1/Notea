package com.fastek.notea.enseignant.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fastek.notea.diagnostic.Journal
import com.fastek.notea.data.local.entity.TypeNote
import com.fastek.notea.enseignant.data.entity.Evaluation
import com.fastek.notea.enseignant.data.entity.Inscrit
import com.fastek.notea.enseignant.data.entity.NoteEleve
import com.fastek.notea.enseignant.data.entity.PeriodeClasse
import com.fastek.notea.enseignant.data.repository.ResultatReception
import com.fastek.notea.enseignant.domain.Identite
import com.fastek.notea.enseignant.domain.NomEleve
import com.fastek.notea.enseignant.export.PdfBulletins
import com.fastek.notea.enseignant.export.EnteteBulletin
import com.fastek.notea.enseignant.export.PdfTableau
import com.fastek.notea.enseignant.domain.ListeElevesParser
import com.fastek.notea.enseignant.importation.ResultatImport
import com.fastek.notea.enseignant.importation.lireFichierListe
import com.fastek.notea.enseignant.importation.lireTexteBrut
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

private val FORMAT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun ClasseScreen(vm: ClasseViewModel, onRetour: () -> Unit) {
    val classe by vm.classe.collectAsState()
    val professeur by vm.professeur.collectAsState()
    val periodes by vm.periodes.collectAsState()
    val numero by vm.numero.collectAsState()
    val inscrits by vm.inscrits.collectAsState()
    val evaluations by vm.evaluations.collectAsState()
    val notes by vm.notes.collectAsState()
    val resultats by vm.resultats.collectAsState()
    val bulletins by vm.bulletins.collectAsState()
    val contexte = LocalContext.current
    val scope = rememberCoroutineScope()
    var onglet by rememberSaveable { mutableIntStateOf(0) }
    var enSaisie by remember { mutableStateOf<Evaluation?>(null) }
    var menuPartage by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoErreur by remember { mutableStateOf(false) }
    var occupe by remember { mutableStateOf(false) }

    val estPp = classe?.pp == true
    val titres = if (estPp) listOf("Élèves", "Notes", "Tableau", "Stats", "Bulletin") else listOf("Élèves", "Notes", "Tableau", "Stats")
    // Si le mode PP est retiré de la classe alors que l'onglet Bulletin est ouvert, on revient aux élèves.
    val ongletAffiche = if (onglet >= titres.size) 0 else onglet
    val nomPeriode = professeur?.typeEtablissement?.nomPeriode ?: "Période"

    BackHandler(enabled = enSaisie != null) { enSaisie = null }

    fun signaler(texte: String?, erreur: Boolean = false) {
        info = texte
        infoErreur = erreur
    }

    /** Crée un fichier, puis le partage ; l'échec est écrit au journal et montré à l'écran. */
    fun produire(action: String, travail: suspend () -> Unit) {
        if (occupe) return
        scope.launch {
            occupe = true
            signaler(null)
            try {
                travail()
                Journal.ok(action)
            } catch (e: Exception) {
                Journal.erreur(action, e)
                signaler("Action impossible : ${e.message ?: e.javaClass.simpleName}", erreur = true)
            } finally {
                occupe = false
            }
        }
    }

    fun exporterTableauPdf() {
        val c = classe ?: return
        val p = professeur ?: return
        produire("export.pdf.tableau") {
            val tableau = construireTableauPdf(c, p, nomPeriode, numero, inscrits, evaluations, notes, resultats)
            val fichier = creerFichierPdf(contexte, "Tableau_${c.nom}_${nomPeriode}_$numero") { PdfTableau.ecrire(tableau, it) }
            partagerPdf(contexte, fichier)
        }
    }

    fun envoyerAuPp() {
        val c = classe ?: return
        val p = professeur ?: return
        produire("export.fichierPp") {
            val contenu = vm.fichierPourPp()
            if (contenu == null) {
                signaler("Profil introuvable.", erreur = true)
            } else {
                val fichier = creerFichierTexte(contexte, "NoteaTrick_${p.matiere}_${c.nom}", "json", contenu)
                partagerFichier(contexte, fichier, "application/json", "Envoyer au professeur principal")
            }
        }
    }

    fun bulletinsPdf() {
        val c = classe ?: return
        val p = professeur ?: return
        val bc = bulletins.classe ?: return
        produire("export.pdf.bulletins") {
            val entete = EnteteBulletin(
                etablissement = p.etablissement,
                anneeScolaire = p.anneeScolaire,
                nomClasse = c.nom,
                libellePeriode = "$nomPeriode $numero",
                abreviationPeriode = if (nomPeriode.startsWith("Trim", ignoreCase = true)) "Trim." else "Sem.",
                professeurPrincipal = "${p.prenom} ${p.nom}".trim()
            )
            val fichier = creerFichierPdf(contexte, "Bulletins_${c.nom}_${nomPeriode}_$numero") { PdfBulletins.ecrire(bc, entete, it) }
            partagerPdf(contexte, fichier)
        }
    }

    fun relevePdf() {
        val c = classe ?: return
        val p = professeur ?: return
        val bc = bulletins.classe ?: return
        produire("export.pdf.releve") {
            val tableau = construireRelevePdf(bc, c, p, nomPeriode)
            val fichier = creerFichierPdf(contexte, "Releve_${c.nom}_${nomPeriode}_$numero") { PdfTableau.ecrire(tableau, it) }
            partagerPdf(contexte, fichier)
        }
    }

    val lanceurReception = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val texte = lireTexteBrut(contexte, uri)
                if (texte == null) {
                    signaler("Impossible de lire ce fichier.", erreur = true)
                } else {
                    vm.recevoirFichier(texte) { resultat ->
                        signaler(messageReception(resultat), erreur = resultat is ResultatReception.Refuse)
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        val saisie = enSaisie
        if (saisie != null) {
            SaisieRapide(
                evaluation = saisie,
                libelle = libelleEvaluation(saisie, evaluations),
                inscrits = inscrits,
                notes = notes,
                onSaisir = vm::saisirNote,
                onTerminer = { enSaisie = null }
            )
        } else {
            EnTete(
                titre = classe?.nom.orEmpty(),
                sousTitre = professeur?.matiere,
                gauche = { BoutonEntete("‹ Retour", onRetour) },
                droite = {
                    Box {
                        BoutonEntete(if (occupe) "…" else "Partager ▾") { menuPartage = true }
                        DropdownMenu(expanded = menuPartage, onDismissRequest = { menuPartage = false }) {
                            DropdownMenuItem(
                                text = { Text("Tableau en PDF") },
                                onClick = { menuPartage = false; exporterTableauPdf() }
                            )
                            DropdownMenuItem(
                                text = { Text("Envoyer au professeur principal") },
                                onClick = { menuPartage = false; envoyerAuPp() }
                            )
                        }
                    }
                }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PuceInfo("coef. ${classe?.coefficient ?: 1}")
                    PuceInfo(pluriel(inscrits.size, "élève"))
                    if (estPp) PuceInfo("PP")
                }
            }
            OngletsPilules(
                titres = titres,
                selection = ongletAffiche,
                onChoisir = { onglet = it },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
            )
            if (ongletAffiche != 0) {
                SelecteurPeriode(
                    periodes = periodes,
                    nomPeriode = nomPeriode,
                    numero = numero,
                    onChoisir = vm::choisirPeriode
                )
            }
            info?.let { texte ->
                Text(
                    texte,
                    color = if (infoErreur) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (ongletAffiche) {
                    0 -> Centre { ElevesTab(inscrits, vm) }
                    1 -> Centre { NotesTab(evaluations, notes, inscrits.size, vm, onSaisir = { enSaisie = it }) }
                    2 -> GrilleTab(inscrits, evaluations, notes, resultats, onSaisir = vm::saisirNote, onExporterPdf = ::exporterTableauPdf)
                    3 -> Centre { StatsTab(resultats) }
                    else -> Centre {
                        BulletinsTab(
                            ui = bulletins,
                            nomPeriode = nomPeriode,
                            numeroPeriode = numero,
                            occupe = occupe,
                            onRecevoir = { lanceurReception.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            onRetirer = vm::retirerReception,
                            onBulletinsPdf = ::bulletinsPdf,
                            onRelevePdf = ::relevePdf
                        )
                    }
                }
            }
        }
    }
}

/** Sur une tablette, le contenu reste dans une colonne lisible au lieu de s'étirer sur tout l'écran. */
@Composable
private fun Centre(contenu: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) { contenu() }
    }
}

private fun messageReception(resultat: ResultatReception): String = when (resultat) {
    is ResultatReception.Refuse -> resultat.message
    is ResultatReception.Recu -> buildString {
        append(if (resultat.remplace) "Fichier de ${resultat.matiere} mis à jour" else "Fichier de ${resultat.matiere} reçu")
        if (resultat.professeur.isNotBlank()) append(" (${resultat.professeur})")
        append(" : ${resultat.rapproches} élève(s) reconnu(s) sur ${resultat.eleves}.")
        if (resultat.avertissement != null) append("\n").append(resultat.avertissement)
    }
}

@Composable
private fun SelecteurPeriode(
    periodes: List<PeriodeClasse>,
    nomPeriode: String,
    numero: Int,
    onChoisir: (Int) -> Unit
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        periodes.forEach { p ->
            PuceChoix(texte = "$nomPeriode ${p.numero}", choisie = p.numero == numero, onClick = { onChoisir(p.numero) })
        }
    }
}

// --- Élèves -------------------------------------------------------------------------------------

@Composable
private fun ElevesTab(inscrits: List<Inscrit>, vm: ClasseViewModel) {
    var ajout by remember { mutableStateOf(false) }
    var collage by remember { mutableStateOf(false) }
    var edition by remember { mutableStateOf<Inscrit?>(null) }
    var texteImporte by remember { mutableStateOf("") }
    var reconnu by remember { mutableStateOf(false) }
    var lecture by remember { mutableStateOf(false) }
    var messageImport by remember { mutableStateOf<String?>(null) }
    var infoAjout by remember { mutableStateOf<String?>(null) }
    val contexte = LocalContext.current
    val scope = rememberCoroutineScope()
    val lanceurImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                lecture = true
                when (val resultat = lireFichierListe(contexte, uri)) {
                    is ResultatImport.Texte -> {
                        messageImport = null
                        texteImporte = resultat.contenu
                        reconnu = resultat.reconnu
                        collage = true
                    }
                    is ResultatImport.Erreur -> messageImport = resultat.message
                }
                lecture = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BoutonPlein("＋  Ajouter", { ajout = true }, Modifier.weight(1f))
                BoutonContour("Coller une liste", { texteImporte = ""; reconnu = false; collage = true }, Modifier.weight(1f))
            }
            BoutonContour(
                if (lecture) "Lecture du document…" else "Importer un fichier (Excel, CSV, PDF, photo)",
                {
                    messageImport = null
                    infoAjout = null
                    lanceurImport.launch(
                        arrayOf(
                            "text/csv", "text/plain", "application/pdf", "image/*",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.ms-excel", "*/*"
                        )
                    )
                },
                Modifier.fillMaxWidth(),
                enabled = !lecture
            )
            messageImport?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            infoAjout?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
        }
        }
        if (inscrits.isEmpty()) {
            item {
                EtatVide(
                    "🧑‍🎓", "Aucun élève",
                    "Ajoute-les un par un, ou colle une liste entière : un élève par ligne."
                )
            }
        }
        run {
            itemsIndexed(inscrits, key = { _, i -> i.id }) { index, inscrit ->
                CarteDouce(Modifier.fillMaxWidth(), onClick = { edition = inscrit }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(initiales(inscrit.nom, inscrit.prenom), Couleurs.pourTexte(inscrit.nom + inscrit.prenom), 40.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(inscrit.nom, style = MaterialTheme.typography.titleSmall)
                            if (inscrit.prenom.isNotBlank()) {
                                Text(
                                    inscrit.prenom, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            "${index + 1}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }
    }

    if (ajout) {
        EleveDialog(
            titre = "Nouvel élève", initial = null, autres = inscrits,
            onValider = { nom, prenom, matricule -> vm.ajouterInscrit(nom, prenom, matricule) { ok -> if (ok) ajout = false } },
            onSupprimer = null,
            onFermer = { ajout = false }
        )
    }
    edition?.let { inscrit ->
        EleveDialog(
            titre = "Modifier l'élève", initial = inscrit, autres = inscrits.filter { it.id != inscrit.id },
            onValider = { nom, prenom, matricule -> vm.modifierInscrit(inscrit, nom, prenom, matricule) { ok -> if (ok) edition = null } },
            onSupprimer = { vm.supprimerInscrit(inscrit); edition = null },
            onFermer = { edition = null }
        )
    }
    if (collage) {
        CollageDialog(
            texteInitial = texteImporte, existants = inscrits, reconnu = reconnu,
            onAjouter = { texte ->
                vm.ajouterListe(texte) { resultat ->
                    collage = false
                    infoAjout = if (resultat.doublons > 0) {
                        pluriel(resultat.ajoutes, "élève") + " ajouté(s), " + pluriel(resultat.doublons, "doublon") + " ignoré(s)."
                    } else {
                        null
                    }
                }
            },
            onFermer = { collage = false }
        )
    }
}

@Composable
private fun EleveDialog(
    titre: String,
    initial: Inscrit?,
    autres: List<Inscrit>,
    onValider: (nom: String, prenom: String, matricule: String) -> Unit,
    onSupprimer: (() -> Unit)?,
    onFermer: () -> Unit
) {
    var nom by remember { mutableStateOf(initial?.nom.orEmpty()) }
    var prenom by remember { mutableStateOf(initial?.prenom.orEmpty()) }
    var matricule by remember { mutableStateOf(initial?.matricule.orEmpty()) }
    val focus = LocalFocusManager.current
    val doublon = remember(nom, prenom, matricule, autres) {
        nom.isNotBlank() && NomEleve.trouverDoublon(
            Identite(nom.trim(), prenom.trim(), matricule.trim()),
            autres.map { Identite(it.nom, it.prenom, it.matricule) }
        ) != null
    }
    val valide = nom.isNotBlank() && !doublon
    Dialogue(
        titre = titre,
        onFermer = onFermer,
        confirmer = {
            TextButton(enabled = valide, onClick = { onValider(nom, prenom, matricule) }) { Text("Valider") }
        },
        annuler = {
            Row {
                if (onSupprimer != null) {
                    TextButton(onClick = onSupprimer) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onFermer) { Text("Annuler") }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Champ(
                nom, { nom = it }, "Nom",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                erreur = if (doublon) "Un élève de cette classe porte déjà ce nom." else null
            )
            Champ(
                prenom, { prenom = it }, "Prénoms",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
            )
            Champ(
                matricule, { matricule = it }, "Matricule (facultatif)",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valide) onValider(nom, prenom, matricule) else focus.clearFocus() })
            )
        }
    }
}

@Composable
private fun CollageDialog(
    texteInitial: String,
    existants: List<Inscrit>,
    reconnu: Boolean,
    onAjouter: (String) -> Unit,
    onFermer: () -> Unit
) {
    var texte by remember { mutableStateOf(texteInitial) }
    val eleves = remember(texte) { ListeElevesParser.analyser(texte) }
    val doublons = remember(eleves, existants) {
        NomEleve.compterDoublons(
            eleves.filter { it.nom.isNotBlank() }.map { Identite(it.nom.trim(), it.prenom.trim(), it.matricule.trim()) },
            existants.map { Identite(it.nom, it.prenom, it.matricule) }
        )
    }
    val nombre = eleves.count { it.nom.isNotBlank() } - doublons
    Dialogue(
        titre = if (texteInitial.isBlank()) "Coller une liste" else "Liste importée",
        onFermer = onFermer,
        confirmer = { TextButton(enabled = nombre > 0, onClick = { onAjouter(texte) }) { Text("Ajouter") } },
        annuler = { TextButton(onClick = onFermer) { Text("Annuler") } }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (reconnu) "Texte reconnu automatiquement : vérifie et corrige les noms avant d'ajouter."
                else "Un élève par ligne : « NOM Prénoms », ou séparés par « ; » ou une tabulation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Champ(texte, { texte = it }, "Liste des élèves", singleLine = false, minLines = 6, maxLines = 10)
            Text(
                (if (nombre > 1) "$nombre élèves à ajouter" else "$nombre élève à ajouter") +
                    if (doublons > 0) " · " + pluriel(doublons, "doublon") + " ignoré(s)" else "",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

// --- Notes et évaluations -------------------------------------------------------------------------

@Composable
private fun NotesTab(
    evaluations: List<Evaluation>,
    notes: List<NoteEleve>,
    effectif: Int,
    vm: ClasseViewModel,
    onSaisir: (Evaluation) -> Unit
) {
    var ajout by remember { mutableStateOf(false) }
    var suppression by remember { mutableStateOf<Evaluation?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        BoutonPlein(
            "＋  Nouvelle évaluation", { message = null; ajout = true },
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )
        message?.let {
            Text(
                it, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (evaluations.isEmpty()) {
            EtatVide(
                "✏️", "Aucune évaluation",
                "Crée une interrogation ou un devoir pour cette période, puis saisis les notes."
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(evaluations, key = { it.id }) { ev ->
                val saisies = notes.count { it.evaluationId == ev.id }
                CarteEvaluation(
                    libelle = libelleEvaluation(ev, evaluations),
                    evaluation = ev, saisies = saisies, effectif = effectif,
                    onSaisir = { onSaisir(ev) },
                    onSupprimer = { suppression = ev }
                )
            }
        }
    }

    if (ajout) {
        EvaluationDialog(
            onValider = { type, intitule ->
                vm.ajouterEvaluation(type, intitule) { reussi ->
                    if (!reussi) message = "Cette période compte déjà 2 devoirs."
                }
                ajout = false
            },
            onFermer = { ajout = false }
        )
    }
    suppression?.let { ev ->
        Dialogue(
            titre = "Supprimer cette évaluation ?",
            onFermer = { suppression = null },
            confirmer = { TextButton(onClick = { vm.supprimerEvaluation(ev); suppression = null }) { Text("Supprimer") } },
            annuler = { TextButton(onClick = { suppression = null }) { Text("Annuler") } }
        ) {
            Text("Toutes les notes saisies pour « ${libelleEvaluation(ev, evaluations)} » seront effacées.")
        }
    }
}

@Composable
private fun CarteEvaluation(
    libelle: String,
    evaluation: Evaluation,
    saisies: Int,
    effectif: Int,
    onSaisir: () -> Unit,
    onSupprimer: () -> Unit
) {
    val estDevoir = evaluation.type == TypeNote.DEVOIR
    val couleur = if (estDevoir) Couleurs.Orange else Couleurs.BleuVif
    var menu by remember { mutableStateOf(false) }
    val fraction = if (effectif == 0) 0f else saisies.toFloat() / effectif
    CarteDouce(Modifier.fillMaxWidth(), onClick = onSaisir) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(couleur))
            Column(Modifier.padding(16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(libelle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            (if (estDevoir) "Devoir" else "Interrogation") + " · ${evaluation.date.format(FORMAT_DATE)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = couleur
                        )
                    }
                    Box {
                        Text(
                            "⋮",
                            modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; onSupprimer() })
                        }
                    }
                }
                ProgressionFine(fraction, if (saisies == effectif && effectif > 0) Couleurs.Succes else couleur)
                Text(
                    "$saisies / $effectif notes saisies",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EvaluationDialog(onValider: (TypeNote, String) -> Unit, onFermer: () -> Unit) {
    var type by remember { mutableStateOf(TypeNote.INTERROGATION) }
    var intitule by remember { mutableStateOf("") }
    Dialogue(
        titre = "Nouvelle évaluation",
        onFermer = onFermer,
        confirmer = { TextButton(onClick = { onValider(type, intitule) }) { Text("Créer") } },
        annuler = { TextButton(onClick = onFermer) { Text("Annuler") } }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PuceChoix("Interrogation", type == TypeNote.INTERROGATION) { type = TypeNote.INTERROGATION }
                PuceChoix("Devoir", type == TypeNote.DEVOIR) { type = TypeNote.DEVOIR }
            }
            Champ(intitule, { intitule = it }, "Intitulé (facultatif)")
        }
    }
}

/** Saisie élève par élève : le clavier passe à l'élève suivant. Une case vide = élève absent. */
@Composable
private fun SaisieRapide(
    evaluation: Evaluation,
    libelle: String,
    inscrits: List<Inscrit>,
    notes: List<NoteEleve>,
    onSaisir: (evaluationId: Long, inscritId: Long, valeur: Double?) -> Unit,
    onTerminer: () -> Unit
) {
    val focus = LocalFocusManager.current
    val textes = remember(evaluation.id) {
        mutableStateMapOf<Long, String>().also { carte ->
            notes.filter { it.evaluationId == evaluation.id }.forEach { carte[it.inscritId] = formaterNote(it.valeur) }
        }
    }
    val saisies = textes.values.count { it.isNotBlank() }
    val fraction = if (inscrits.isEmpty()) 0f else saisies.toFloat() / inscrits.size

    EnTete(
        titre = libelle,
        sousTitre = "$saisies / ${inscrits.size} notes · sur 20 · case vide si absent",
        droite = { BoutonEntete("Terminer", onTerminer) }
    ) {
        ProgressionFine(fraction, Color.White, fond = Color.White.copy(alpha = 0.25f))
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(inscrits, key = { _, i -> i.id }) { index, inscrit ->
            val dernier = index == inscrits.lastIndex
            val texte = textes[inscrit.id].orEmpty()
            val valeur = texte.replace(',', '.').toDoubleOrNull()
            val erreur = texte.isNotEmpty() && (valeur == null || valeur > 20.0)
            val teinte = when {
                erreur -> MaterialTheme.colorScheme.error
                valeur != null -> Couleurs.pourMoyenne(valeur)
                else -> MaterialTheme.colorScheme.outline
            }
            CarteDouce(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(initiales(inscrit.nom, inscrit.prenom), Couleurs.pourTexte(inscrit.nom + inscrit.prenom), 40.dp)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(inscrit.nom, style = MaterialTheme.typography.titleSmall)
                        if (inscrit.prenom.isNotBlank()) {
                            Text(
                                inscrit.prenom, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedTextField(
                        value = texte,
                        onValueChange = { saisi ->
                            // La frappe qui ferait dépasser 20 est ignorée : impossible de saisir plus de 20.
                            val propre = filtrerSaisieNote(saisi, texte)
                            textes[inscrit.id] = propre
                            val v = propre.replace(',', '.').toDoubleOrNull()
                            when {
                                propre.isEmpty() -> onSaisir(evaluation.id, inscrit.id, null)
                                v != null -> onSaisir(evaluation.id, inscrit.id, v)
                                else -> Unit
                            }
                        },
                        isError = erreur,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center, color = teinte),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = teinte,
                            unfocusedBorderColor = teinte.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.width(88.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = if (dernier) ImeAction.Done else ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focus.moveFocus(FocusDirection.Down) },
                            onDone = { focus.clearFocus() }
                        )
                    )
                }
            }
        }
    }
}

// --- Statistiques ----------------------------------------------------------------------------------

@Composable
private fun StatsTab(resultats: ResultatsUi) {
    val s = resultats.periode.stats
    val classement = remember(resultats) {
        resultats.lignes.sortedWith(
            compareBy<LigneUi>({ it.ligne.rang ?: Int.MAX_VALUE }, { nomComplet(it.inscrit).lowercase() })
        )
    }
    val tranches = listOf("0 à 5", "5 à 10", "10 à 15", "15 à 20")
    val couleursTranches = listOf(Couleurs.Danger, Couleurs.Alerte, Couleurs.BleuVif, Couleurs.Succes)
    val maximum = (s.repartition.maxOrNull() ?: 1).coerceAtLeast(1)

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CarteDouce(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnneauMoyenne(s.moyenneClasse, 116.dp)
                    Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Moyenne de la classe", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${s.effectifNote} élève(s) sur ${resultats.lignes.size} ont une moyenne",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Indicateur("Plus forte", formaterMoyenne(s.plusForte), Couleurs.Succes, Modifier.weight(1f))
                Indicateur("Plus faible", formaterMoyenne(s.plusFaible), Couleurs.Danger, Modifier.weight(1f))
                Indicateur("Réussite", formaterTaux(s.tauxReussite), Couleurs.BleuVif, Modifier.weight(1f))
            }
        }
        item {
            CarteDouce(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Répartition des moyennes", style = MaterialTheme.typography.titleMedium)
                    tranches.forEachIndexed { i, titre ->
                        val effectif = s.repartition.getOrElse(i) { 0 }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(titre, Modifier.width(60.dp), style = MaterialTheme.typography.bodySmall)
                            ProgressionFine(effectif.toFloat() / maximum, couleursTranches[i], Modifier.weight(1f))
                            Text(
                                "$effectif", Modifier.width(32.dp).padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }
        }
        item { TitreSection("CLASSEMENT") }
        if (classement.isEmpty()) {
            item { EtatVide("🏆", "Pas encore de classement", "Ajoute des élèves et saisis des notes pour voir les rangs.") }
        }
        items(classement, key = { it.inscrit.id }) { ligne ->
            val rang = ligne.ligne.rang
            CarteDouce(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                        when (rang) {
                            1 -> Text("🥇", fontSize = 24.sp)
                            2 -> Text("🥈", fontSize = 24.sp)
                            3 -> Text("🥉", fontSize = 24.sp)
                            null -> Text("—", color = MaterialTheme.colorScheme.outline)
                            else -> Text(
                                "$rang", style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(Modifier.padding(start = 8.dp).weight(1f)) {
                        Text(ligne.inscrit.nom, style = MaterialTheme.typography.titleSmall)
                        if (ligne.inscrit.prenom.isNotBlank()) {
                            Text(
                                ligne.inscrit.prenom, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val couleur = Couleurs.pourMoyenne(ligne.ligne.moyenne)
                    Box(
                        Modifier.clip(CircleShape).background(couleur.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            formaterMoyenne(ligne.ligne.moyenne), color = couleur,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Indicateur(libelle: String, valeur: String, couleur: Color, modifier: Modifier) {
    CarteDouce(modifier) {
        Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(valeur, color = couleur, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                libelle, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// --- Tableau complet des notes ---------------------------------------------------------------------

/**
 * Toutes les notes de la période dans un tableau : une ligne par élève ; les interrogations, leur moyenne,
 * les devoirs, puis la moyenne de la période et le rang. Les notes se corrigent directement dans les cases ;
 * le tableau défile horizontalement (le nom de l'élève reste visible), s'enregistre au fil de la frappe et
 * adapte la largeur de ses colonnes à l'écran.
 */
@Composable
private fun GrilleTab(
    inscrits: List<Inscrit>,
    evaluations: List<Evaluation>,
    notes: List<NoteEleve>,
    resultats: ResultatsUi,
    onSaisir: (evaluationId: Long, inscritId: Long, valeur: Double?) -> Unit,
    onExporterPdf: () -> Unit
) {
    if (inscrits.isEmpty() || evaluations.isEmpty()) {
        EtatVide(
            "🧮", "Le tableau est vide",
            "Ajoute des élèves et au moins une évaluation : toutes les notes apparaîtront ici, modifiables d'un coup d'œil."
        )
        return
    }
    val defilement = rememberScrollState()
    val focus = LocalFocusManager.current
    val interros = remember(evaluations) { evaluations.filter { it.type == TypeNote.INTERROGATION } }
    val devoirs = remember(evaluations) { evaluations.filter { it.type == TypeNote.DEVOIR } }
    val notesParCase = remember(notes) { notes.associate { (it.evaluationId to it.inscritId) to it.valeur } }
    val lignesParEleve = remember(resultats) { resultats.lignes.associateBy { it.inscrit.id } }
    // Texte en cours de frappe : il masque la valeur enregistrée pour ne pas effacer « 12, » pendant qu'on tape « 12,5 ».
    val saisies = remember(evaluations.map { it.id }) { mutableStateMapOf<Pair<Long, Long>, String>() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val largeurNom = (maxWidth * 0.3f).coerceIn(96.dp, 168.dp)
        val largeurCellule = when {
            maxWidth < 360.dp -> 56.dp
            maxWidth < 600.dp -> 64.dp
            else -> 76.dp
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "I = interrogation · D = devoir · touche une case pour corriger la note",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onExporterPdf) { Text("PDF") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Élève", Modifier.width(largeurNom), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.weight(1f).horizontalScroll(defilement)) {
                    interros.forEach { ev -> EnteteEvaluation(ev, evaluations, largeurCellule) }
                    EnteteColonne("Moy. I", largeurCellule)
                    devoirs.forEach { ev -> EnteteEvaluation(ev, evaluations, largeurCellule) }
                }
                EnteteColonne("Moy.", largeurCellule)
                EnteteColonne("Rang", largeurCellule)
            }
            HorizontalDivider()
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                itemsIndexed(inscrits, key = { _, i -> i.id }) { index, inscrit ->
                    val ligne = lignesParEleve[inscrit.id]?.ligne
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(Modifier.width(largeurNom), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}.", Modifier.width(28.dp), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline
                            )
                            // Un nom trop long pour la colonne se fait défiler du doigt au lieu d'être coupé.
                            Text(
                                nomComplet(inscrit),
                                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, softWrap = false
                            )
                        }
                        Row(Modifier.weight(1f).horizontalScroll(defilement), verticalAlignment = Alignment.CenterVertically) {
                            interros.forEach { ev ->
                                CelluleEvaluation(ev, inscrit, notesParCase, saisies, largeurCellule, onSaisir) {
                                    focus.moveFocus(FocusDirection.Down)
                                }
                            }
                            CelluleMoyenne(ligne?.moyenneInterro, largeurCellule)
                            devoirs.forEach { ev ->
                                CelluleEvaluation(ev, inscrit, notesParCase, saisies, largeurCellule, onSaisir) {
                                    focus.moveFocus(FocusDirection.Down)
                                }
                            }
                        }
                        CelluleMoyenne(ligne?.moyenne, largeurCellule)
                        Text(
                            ligne?.rang?.toString() ?: "—", Modifier.width(largeurCellule),
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun EnteteColonne(titre: String, largeur: Dp) {
    Text(titre, Modifier.width(largeur), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun EnteteEvaluation(ev: Evaluation, toutes: List<Evaluation>, largeur: Dp) {
    val couleur = if (ev.type == TypeNote.DEVOIR) Couleurs.Orange else Couleurs.BleuVif
    Column(Modifier.width(largeur), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(libelleCourtEvaluation(ev, toutes), color = couleur, style = MaterialTheme.typography.labelLarge)
        Text(
            ev.date.format(DateTimeFormatter.ofPattern("dd/MM")),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CelluleMoyenne(moyenne: Double?, largeur: Dp) {
    val teinte = Couleurs.pourMoyenne(moyenne)
    Box(Modifier.width(largeur), contentAlignment = Alignment.Center) {
        if (moyenne != null) {
            Box(
                Modifier.clip(CircleShape).background(teinte.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(formaterMoyenne(moyenne), color = teinte, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        } else {
            Text("—", color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun CelluleEvaluation(
    ev: Evaluation,
    inscrit: Inscrit,
    notesParCase: Map<Pair<Long, Long>, Double>,
    saisies: MutableMap<Pair<Long, Long>, String>,
    largeur: Dp,
    onSaisir: (evaluationId: Long, inscritId: Long, valeur: Double?) -> Unit,
    onSuivant: () -> Unit
) {
    val cle = ev.id to inscrit.id
    val texte = saisies[cle] ?: notesParCase[cle]?.let { formaterNote(it) }.orEmpty()
    CelluleNote(
        texte = texte,
        largeur = largeur,
        onChange = { saisi ->
            val propre = filtrerSaisieNote(saisi, texte)
            saisies[cle] = propre
            val v = propre.replace(',', '.').toDoubleOrNull()
            when {
                propre.isEmpty() -> onSaisir(ev.id, inscrit.id, null)
                v != null -> onSaisir(ev.id, inscrit.id, v)
                else -> Unit
            }
        },
        onSuivant = onSuivant
    )
}

@Composable
private fun CelluleNote(texte: String, largeur: Dp, onChange: (String) -> Unit, onSuivant: () -> Unit) {
    val valeur = texte.replace(',', '.').toDoubleOrNull()
    val couleur = if (valeur != null) Couleurs.pourMoyenne(valeur) else MaterialTheme.colorScheme.onSurfaceVariant
    BasicTextField(
        value = texte,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleSmall.copy(textAlign = TextAlign.Center, color = couleur),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { onSuivant() }),
        modifier = Modifier.width(largeur).padding(horizontal = 3.dp).height(40.dp),
        decorationBox = { champ ->
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) { champ() }
        }
    )
}
