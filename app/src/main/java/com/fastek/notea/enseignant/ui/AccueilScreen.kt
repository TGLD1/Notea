package com.fastek.notea.enseignant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fastek.notea.diagnostic.Journal
import com.fastek.notea.enseignant.data.entity.Classe
import com.fastek.notea.enseignant.data.entity.Creneau
import com.fastek.notea.enseignant.data.entity.Professeur
import com.fastek.notea.enseignant.domain.ApercuClasse
import com.fastek.notea.enseignant.domain.EmploiDuTemps
import kotlinx.coroutines.launch
import java.time.LocalDateTime

@Composable
fun AccueilScreen(
    vm: EnseignantViewModel,
    professeur: Professeur,
    onOuvrirClasse: (Long) -> Unit,
    onParametres: () -> Unit,
    onEmploiDuTemps: () -> Unit
) {
    val classes by vm.classes.collectAsState()
    val totalEleves by vm.totalEleves.collectAsState()
    val erreurVm by vm.erreur.collectAsState()
    val creneaux by vm.creneaux.collectAsState()
    val contexte = LocalContext.current
    val scope = rememberCoroutineScope()
    var creation by remember { mutableStateOf(false) }
    var edition by remember { mutableStateOf<Classe?>(null) }
    var suppression by remember { mutableStateOf<Classe?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportEnCours by remember { mutableStateOf(false) }

    fun ouvrirCreation() {
        Journal.ok("ui.nouvelleClasse")
        creation = true
    }

    fun exporter() {
        scope.launch {
            exportEnCours = true
            message = null
            try {
                val export = vm.preparerExport()
                if (export == null || export.classes.isEmpty()) {
                    message = "Aucune classe à exporter."
                } else {
                    partagerExcel(contexte, creerFichierExcel(contexte, export))
                    Journal.ok("export.excel", "classeur enseignant")
                }
            } catch (e: Exception) {
                message = "Erreur lors de l'export : ${e.message}"
                Journal.erreur("export.excel", e)
            } finally {
                exportEnCours = false
            }
        }
    }

    FondEcran {
        Column(Modifier.fillMaxSize()) {
            EnTete(
                titre = "Bonjour, ${professeur.prenom.trim().substringBefore(' ').ifBlank { professeur.nom }}",
                sousTitre = "${professeur.matiere} · ${professeur.anneeScolaire}",
                droite = { BoutonEntete("Réglages", onParametres) }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PuceInfo(pluriel(classes.size, "classe"))
                    PuceInfo(pluriel(totalEleves, "élève"))
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                erreurVm?.let { texte -> item { BandeauErreur(texte, onFermer = vm::effacerErreur) } }
                message?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                if (classes.isEmpty()) {
                    item {
                        EtatVide(
                            "📚", "Aucune classe pour le moment",
                            "Crée ta première classe, puis ajoute tes élèves."
                        )
                    }
                    item {
                        BoutonPlein("＋  Créer ma première classe", onClick = ::ouvrirCreation, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    item {
                        BoutonPlein("＋  Nouvelle classe", onClick = ::ouvrirCreation, modifier = Modifier.fillMaxWidth())
                    }
                    item { CarteEmploiDuTemps(creneaux, classes.associate { it.id to it.nom }, onEmploiDuTemps) }
                    item { TitreSection("MES CLASSES") }
                    items(classes, key = { it.id }) { classe ->
                        val apercu by remember(classe.id) { vm.apercu(classe.id) }
                            .collectAsState(initial = ApercuClasse.VIDE)
                        CarteClasse(
                            classe = classe, apercu = apercu,
                            prefixePeriode = professeur.typeEtablissement.nomPeriode.take(1),
                            onOuvrir = { onOuvrirClasse(classe.id) },
                            onModifier = { edition = classe },
                            onSupprimer = { suppression = classe }
                        )
                    }
                    item { Spacer(Modifier.height(4.dp)) }
                    item { CarteExport(enCours = exportEnCours, onExporter = ::exporter) }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = ::ouvrirCreation,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape
        ) { Text("＋  Nouvelle classe", style = MaterialTheme.typography.labelLarge) }
    }

    if (creation) {
        ClasseDialog(
            titre = "Nouvelle classe", nomInitial = "", coefficientInitial = 1, ppInitial = false,
            onValider = { nom, coefficient, pp -> vm.creerClasse(nom, coefficient, pp); creation = false },
            onFermer = { creation = false }
        )
    }
    edition?.let { classe ->
        ClasseDialog(
            titre = "Modifier la classe", nomInitial = classe.nom, coefficientInitial = classe.coefficient,
            ppInitial = classe.pp,
            onValider = { nom, coefficient, pp -> vm.modifierClasse(classe, nom, coefficient, pp); edition = null },
            onFermer = { edition = null }
        )
    }
    suppression?.let { classe ->
        Dialogue(
            titre = "Supprimer « ${classe.nom} » ?",
            onFermer = { suppression = null },
            confirmer = { TextButton(onClick = { vm.supprimerClasse(classe); suppression = null }) { Text("Supprimer") } },
            annuler = { TextButton(onClick = { suppression = null }) { Text("Annuler") } }
        ) {
            Text("Les élèves, les évaluations et toutes les notes de cette classe seront effacés. Cette action est définitive.")
        }
    }
}

@Composable
private fun CarteClasse(
    classe: Classe,
    apercu: ApercuClasse,
    prefixePeriode: String,
    onOuvrir: () -> Unit,
    onModifier: () -> Unit,
    onSupprimer: () -> Unit
) {
    val couleur = Couleurs.pourTexte(classe.nom)
    var menu by remember { mutableStateOf(false) }
    CarteDouce(Modifier.fillMaxWidth(), onClick = onOuvrir) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(initialesClasse(classe.nom), couleur, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(classe.nom, style = MaterialTheme.typography.titleMedium)
                Text(
                    pluriel(apercu.effectif, "élève") + " · coef. ${classe.coefficient}" + if (classe.pp) " · PP" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (apercu.effectif > 0) {
                    ProgressionFine(
                        fraction = apercu.elevesNotes.toFloat() / apercu.effectif,
                        couleur = if (apercu.elevesNotes == apercu.effectif) Couleurs.Succes else couleur
                    )
                    Text(
                        if (apercu.elevesNotes == 0) "Aucune moyenne pour l'instant"
                        else "${apercu.elevesNotes}/${apercu.effectif} élèves notés",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (apercu.moyenne != null) {
                val teinte = Couleurs.pourMoyenne(apercu.moyenne)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.clip(CircleShape).background(teinte.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            formaterMoyenne(apercu.moyenne), color = teinte,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp
                        )
                    }
                    Text(
                        "moy. $prefixePeriode${apercu.numeroPeriode ?: ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box {
                Text(
                    "⋮",
                    modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Modifier") }, onClick = { menu = false; onModifier() })
                    DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; onSupprimer() })
                }
            }
        }
    }
}

@Composable
private fun CarteEmploiDuTemps(creneaux: List<Creneau>, noms: Map<Long, String>, onOuvrir: () -> Unit) {
    val prochain = remember(creneaux) { EmploiDuTemps.prochainCours(creneaux, LocalDateTime.now()) }
    val detail = when {
        creneaux.isEmpty() -> "Ajoute tes cours et tes rappels de cours."
        prochain == null -> pluriel(creneaux.size, "cours") + " par semaine"
        prochain.enCours ->
            "En cours : ${noms[prochain.creneau.classeId] ?: "cours"} · jusqu'à ${EmploiDuTemps.heure(prochain.creneau.fin)}"
        else ->
            "Prochain : ${noms[prochain.creneau.classeId] ?: "cours"} · " +
                "${EmploiDuTemps.JOURS_COURTS[prochain.creneau.jour - 1]} ${EmploiDuTemps.heure(prochain.creneau.debut)}"
    }
    CarteDouce(Modifier.fillMaxWidth(), onClick = onOuvrir) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(12.dp)
            ) { Text("📅", fontSize = 22.sp) }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text("Emploi du temps", style = MaterialTheme.typography.titleMedium)
                Text(
                    detail, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun BandeauErreur(texte: String, onFermer: () -> Unit) {
    CarteDouce(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                texte, modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = onFermer) { Text("OK") }
        }
    }
}

@Composable
private fun CarteExport(enCours: Boolean, onExporter: () -> Unit) {
    CarteDouce(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(12.dp)
                ) { Text("📊", fontSize = 22.sp) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Exporter vers Excel", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Une feuille par classe, avec moyennes, rangs et statistiques.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            BoutonPlein(
                if (enCours) "Création du classeur…" else "Créer et partager",
                onClick = onExporter, enabled = !enCours, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ClasseDialog(
    titre: String,
    nomInitial: String,
    coefficientInitial: Int,
    ppInitial: Boolean,
    onValider: (nom: String, coefficient: Int, pp: Boolean) -> Unit,
    onFermer: () -> Unit
) {
    var nom by remember { mutableStateOf(nomInitial) }
    var coefficient by remember { mutableStateOf(coefficientInitial.toString()) }
    var pp by remember { mutableStateOf(ppInitial) }
    val coef = coefficient.toIntOrNull()
    val focus = LocalFocusManager.current
    Dialogue(
        titre = titre,
        onFermer = onFermer,
        confirmer = {
            TextButton(enabled = nom.isNotBlank() && coef != null && coef > 0, onClick = { onValider(nom, coef ?: 1, pp) }) {
                Text("Valider")
            }
        },
        annuler = { TextButton(onClick = onFermer) { Text("Annuler") } }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Champ(
                nom, { nom = it }, "Nom (ex. 3ème A)",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
            )
            Champ(
                coefficient, { coefficient = it.filter(Char::isDigit).take(2) }, "Coefficient de la matière",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { pp = !pp }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Professeur principal de cette classe", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Ajoute l'onglet Bulletin : reçois les fichiers des autres professeurs et construis les bulletins.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = pp, onCheckedChange = { pp = it })
            }
        }
    }
}
