package com.fastek.notea.enseignant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fastek.notea.enseignant.data.entity.ReceptionPp
import com.fastek.notea.enseignant.domain.BulletinEleve

/**
 * Onglet du professeur principal : les matières reçues des autres professeurs, les moyennes générales
 * de la période choisie, et les bulletins en PDF.
 */
@Composable
internal fun BulletinsTab(
    ui: BulletinsUi,
    nomPeriode: String,
    numeroPeriode: Int,
    occupe: Boolean,
    onRecevoir: () -> Unit,
    onRetirer: (ReceptionPp) -> Unit,
    onBulletinsPdf: () -> Unit,
    onRelevePdf: () -> Unit
) {
    var detail by remember { mutableStateOf<BulletinEleve?>(null) }
    var retrait by remember { mutableStateOf<ReceptionPp?>(null) }
    val bc = ui.classe
    val classement = remember(bc) {
        bc?.bulletins.orEmpty().sortedWith(
            compareBy<BulletinEleve>({ it.rang ?: Int.MAX_VALUE }, { "${it.nom} ${it.prenom}".lowercase() })
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            BoutonPlein("＋  Recevoir le fichier d'un professeur", onRecevoir, Modifier.fillMaxWidth())
        }
        item { TitreSection("MATIÈRES DU BULLETIN") }
        if (ui.sources.isEmpty()) {
            item {
                EtatVide(
                    "📋", "Aucune matière pour l'instant",
                    "Chaque professeur de la classe envoie son fichier depuis NoteaTrick (Partager › Envoyer au " +
                        "professeur principal). Reçois-le ici : les moyennes sont rapprochées de ta liste d'élèves."
                )
            }
        }
        items(ui.sources, key = { it.reception?.id ?: -1L }) { source ->
            var menu by remember { mutableStateOf(false) }
            CarteDouce(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(source.matiere, style = MaterialTheme.typography.titleSmall)
                            Text(
                                (if (source.reception == null) "Ma matière" else source.professeur.ifBlank { "Professeur" }) +
                                    " · coef. ${source.coefficient}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (source.reception != null) {
                            Box {
                                Text(
                                    "⋮",
                                    modifier = Modifier.clip(CircleShape).clickable { menu = true }
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Retirer ce fichier") },
                                        onClick = { menu = false; retrait = source.reception }
                                    )
                                }
                            }
                        }
                    }
                    if (source.reception != null) {
                        val complet = source.inconnus.isEmpty()
                        Text(
                            "${source.rapproches} élève(s) reconnu(s) sur ${source.effectif}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (complet) Couleurs.Succes else Couleurs.Alerte
                        )
                        if (!complet) {
                            Text(
                                "Non reconnus : " + source.inconnus.take(4).joinToString(", ") +
                                    if (source.inconnus.size > 4) "…" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (bc != null && classement.isNotEmpty()) {
            item { TitreSection("MOYENNES GÉNÉRALES · $nomPeriode $numeroPeriode") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ResumeBulletin("Moyenne classe", formaterMoyenne(bc.stats.moyenneClasse), Couleurs.BleuVif, Modifier.weight(1f))
                    ResumeBulletin("Plus forte", formaterMoyenne(bc.stats.plusForte), Couleurs.Succes, Modifier.weight(1f))
                    ResumeBulletin("Plus faible", formaterMoyenne(bc.stats.plusFaible), Couleurs.Danger, Modifier.weight(1f))
                }
            }
            items(classement) { b ->
                CarteDouce(Modifier.fillMaxWidth(), onClick = { detail = b }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            formaterRang(b.rang), Modifier.width(44.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(Modifier.weight(1f)) {
                            Text(b.nom, style = MaterialTheme.typography.titleSmall)
                            if (b.prenom.isNotBlank()) {
                                Text(
                                    b.prenom, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val teinte = Couleurs.pourMoyenne(b.moyenneGenerale)
                        Box(
                            Modifier.clip(CircleShape).background(teinte.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(formaterMoyenne(b.moyenneGenerale), color = teinte, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
            item {
                BoutonPlein(
                    if (occupe) "Création du PDF…" else "Bulletins en PDF (un par élève)",
                    onBulletinsPdf, Modifier.fillMaxWidth(), enabled = !occupe
                )
            }
            item {
                BoutonContour(
                    "Relevé de la classe en PDF", onRelevePdf, Modifier.fillMaxWidth(), enabled = !occupe
                )
            }
        }
    }

    detail?.let { b ->
        Dialogue(
            titre = "${b.nom} ${b.prenom}".trim(),
            onFermer = { detail = null },
            confirmer = { TextButton(onClick = { detail = null }) { Text("Fermer") } }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                b.lignes.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l.matiere, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "×${l.coefficient}", Modifier.width(36.dp), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formaterMoyenne(l.moyenne), Modifier.width(60.dp), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.titleSmall,
                            color = Couleurs.pourMoyenne(l.moyenne)
                        )
                    }
                }
                Text(
                    "Moyenne générale : ${formaterMoyenne(b.moyenneGenerale)} · ${formaterRang(b.rang)} sur ${b.effectifClasse}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (b.moyenneAnnuelle != null) {
                    Text(
                        "Moyenne annuelle : ${formaterMoyenne(b.moyenneAnnuelle)} · ${formaterRang(b.rangAnnuel)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
    retrait?.let { r ->
        Dialogue(
            titre = "Retirer ce fichier ?",
            onFermer = { retrait = null },
            confirmer = { TextButton(onClick = { onRetirer(r); retrait = null }) { Text("Retirer") } },
            annuler = { TextButton(onClick = { retrait = null }) { Text("Annuler") } }
        ) {
            Text("« ${r.matiere} » ne figurera plus dans les bulletins tant que le professeur ne t'a pas renvoyé son fichier.")
        }
    }
}

@Composable
private fun ResumeBulletin(libelle: String, valeur: String, couleur: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    CarteDouce(modifier) {
        Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(valeur, color = couleur, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(libelle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
