package com.fastek.notea.enseignant.ui

import android.content.Context
import com.fastek.notea.data.local.entity.TypeNote
import com.fastek.notea.enseignant.data.entity.Classe
import com.fastek.notea.enseignant.data.entity.Evaluation
import com.fastek.notea.enseignant.data.entity.Inscrit
import com.fastek.notea.enseignant.data.entity.NoteEleve
import com.fastek.notea.enseignant.data.entity.Professeur
import com.fastek.notea.enseignant.domain.BulletinClasse
import com.fastek.notea.enseignant.export.CellulePdf
import com.fastek.notea.enseignant.export.ColonnePdf
import com.fastek.notea.enseignant.export.TableauPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

private const val TYPE_PDF = "application/pdf"

private fun nomFichierSur(base: String): String = base.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")

/** Écrit un PDF dans le cache de l'application (dossier « exports », déjà déclaré au FileProvider). */
suspend fun creerFichierPdf(context: Context, nomBase: String, ecrire: (OutputStream) -> Unit): File =
    withContext(Dispatchers.IO) {
        val dossier = File(context.cacheDir, "exports").apply { mkdirs() }
        File(dossier, nomFichierSur(nomBase) + ".pdf").also { fichier ->
            FileOutputStream(fichier).use { flux -> ecrire(flux) }
        }
    }

/** Écrit un fichier texte (par exemple le fichier de classe envoyé au professeur principal) dans le cache. */
suspend fun creerFichierTexte(context: Context, nomBase: String, extension: String, contenu: String): File =
    withContext(Dispatchers.IO) {
        val dossier = File(context.cacheDir, "exports").apply { mkdirs() }
        File(dossier, nomFichierSur(nomBase) + "." + extension).also { it.writeText(contenu, Charsets.UTF_8) }
    }

fun partagerPdf(context: Context, fichier: File) = partagerFichier(context, fichier, TYPE_PDF, "Partager le PDF")

private fun sousTitresClasse(professeur: Professeur, nomPeriode: String, numero: Int): List<String> = listOf(
    "Professeur : ${professeur.prenom} ${professeur.nom}".trim() +
        (if (professeur.etablissement.isNotBlank()) " — ${professeur.etablissement}" else ""),
    "Année scolaire : ${professeur.anneeScolaire} — $nomPeriode $numero"
)

/** Le tableau de notes de la période affichée : interrogations, moyenne des interrogations, devoirs, moyenne et rang. */
fun construireTableauPdf(
    classe: Classe,
    professeur: Professeur,
    nomPeriode: String,
    numero: Int,
    inscrits: List<Inscrit>,
    evaluations: List<Evaluation>,
    notes: List<NoteEleve>,
    resultats: ResultatsUi
): TableauPdf {
    val interros = evaluations.filter { it.type == TypeNote.INTERROGATION }
    val devoirs = evaluations.filter { it.type == TypeNote.DEVOIR }
    val parCase = notes.associate { (it.evaluationId to it.inscritId) to it.valeur }
    val parEleve = resultats.lignes.associateBy { it.inscrit.id }

    val colonnes = mutableListOf(ColonnePdf("N°", 0.55f), ColonnePdf("Nom et prénoms", 4.4f, gauche = true))
    interros.forEach { colonnes.add(ColonnePdf(libelleCourtEvaluation(it, evaluations), 1f)) }
    colonnes.add(ColonnePdf("Moy. I", 1.2f, gras = true))
    devoirs.forEach { colonnes.add(ColonnePdf(libelleCourtEvaluation(it, evaluations), 1f)) }
    colonnes.add(ColonnePdf("Moy. /20", 1.3f, gras = true))
    colonnes.add(ColonnePdf("Rang", 0.8f))

    fun cellule(ev: Evaluation, e: Inscrit): CellulePdf {
        val v = parCase[ev.id to e.id]
        return CellulePdf(if (v == null) "" else formaterNote(v), v)
    }

    val lignes = inscrits.mapIndexed { i, e ->
        val l = parEleve[e.id]?.ligne
        val cellules = mutableListOf(CellulePdf("${i + 1}"), CellulePdf(nomComplet(e)))
        interros.forEach { cellules.add(cellule(it, e)) }
        cellules.add(CellulePdf(l?.moyenneInterro?.let { formaterMoyenne(it) } ?: "", l?.moyenneInterro))
        devoirs.forEach { cellules.add(cellule(it, e)) }
        cellules.add(CellulePdf(l?.moyenne?.let { formaterMoyenne(it) } ?: "", l?.moyenne))
        cellules.add(CellulePdf(l?.rang?.toString() ?: ""))
        cellules
    }

    val s = resultats.periode.stats
    return TableauPdf(
        titre = "${classe.nom} — ${professeur.matiere}",
        sousTitres = sousTitresClasse(professeur, nomPeriode, numero) + "Coefficient : ${classe.coefficient}",
        colonnes = colonnes,
        lignes = lignes,
        pied = listOf(
            "Effectif : ${inscrits.size} · élèves ayant une moyenne : ${s.effectifNote}",
            "Moyenne de la classe : ${formaterMoyenne(s.moyenneClasse)} · plus forte : ${formaterMoyenne(s.plusForte)} · " +
                "plus faible : ${formaterMoyenne(s.plusFaible)} · taux de réussite : ${formaterTaux(s.tauxReussite)}"
        )
    )
}

/** Relevé de la classe pour le professeur principal : une colonne par matière, puis moyenne générale et rang. */
fun construireRelevePdf(
    bulletins: BulletinClasse,
    classe: Classe,
    professeur: Professeur,
    nomPeriode: String
): TableauPdf {
    val colonnes = mutableListOf(ColonnePdf("N°", 0.5f), ColonnePdf("Nom et prénoms", 3.6f, gauche = true))
    bulletins.matieres.forEach { colonnes.add(ColonnePdf("${it.matiere} (${it.coefficient})", 1.3f)) }
    colonnes.add(ColonnePdf("Moy. gén.", 1.3f, gras = true))
    colonnes.add(ColonnePdf("Rang", 0.8f))

    val lignes = bulletins.bulletins.mapIndexed { i, b ->
        val cellules = mutableListOf(CellulePdf("${i + 1}"), CellulePdf("${b.nom} ${b.prenom}".trim()))
        b.lignes.forEach { cellules.add(CellulePdf(texteMoyenne(it.moyenne), it.moyenne)) }
        cellules.add(CellulePdf(texteMoyenne(b.moyenneGenerale), b.moyenneGenerale))
        cellules.add(CellulePdf(if (b.rang == null) "" else formaterRang(b.rang)))
        cellules
    }
    val s = bulletins.stats
    return TableauPdf(
        titre = "${classe.nom} — relevé de notes",
        sousTitres = sousTitresClasse(professeur, nomPeriode, bulletins.numeroPeriode),
        colonnes = colonnes,
        lignes = lignes,
        pied = listOf(
            "Effectif : ${bulletins.bulletins.size} · moyenne de la classe : ${formaterMoyenne(s.moyenneClasse)} · " +
                "plus forte : ${formaterMoyenne(s.plusForte)} · plus faible : ${formaterMoyenne(s.plusFaible)} · " +
                "taux de réussite : ${formaterTaux(s.tauxReussite)}"
        )
    )
}

private fun texteMoyenne(moyenne: Double?): String = if (moyenne == null) "" else formaterMoyenne(moyenne)
