package com.fastek.notea.enseignant.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.fastek.notea.enseignant.domain.BulletinClasse
import com.fastek.notea.enseignant.domain.BulletinCalculator
import com.fastek.notea.enseignant.domain.BulletinEleve
import com.fastek.notea.enseignant.ui.formaterMoyenne
import com.fastek.notea.enseignant.ui.formaterRang
import java.io.OutputStream

/** Informations communes à tous les bulletins d'une classe. */
data class EnteteBulletin(
    val etablissement: String,
    val anneeScolaire: String,
    val nomClasse: String,
    val libellePeriode: String,
    val professeurPrincipal: String
)

/** Écrit les bulletins de notes d'une classe : une page A4 par élève, dans l'ordre de la liste de classe. */
object PdfBulletins {

    private const val LARGEUR = 595
    private const val HAUTEUR = 842
    private const val MARGE = 36f

    private val MARINE = Color.parseColor("#0B2A6B")
    private val GRIS = Color.parseColor("#475069")
    private val FOND_ENTETE = Color.parseColor("#E6ECF8")
    private val TRAIT = Color.parseColor("#B8C2DB")

    fun ecrire(classe: BulletinClasse, entete: EnteteBulletin, sortie: OutputStream) {
        val doc = PdfDocument()
        try {
            val bulletins = classe.bulletins.ifEmpty { emptyList() }
            bulletins.forEachIndexed { i, b ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(LARGEUR, HAUTEUR, i + 1).create())
                dessiner(page.canvas, classe, entete, b)
                doc.finishPage(page)
            }
            if (bulletins.isEmpty()) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(LARGEUR, HAUTEUR, 1).create())
                doc.finishPage(page)
            }
            doc.writeTo(sortie)
        } finally {
            doc.close()
        }
    }

    private fun dessiner(c: android.graphics.Canvas, classe: BulletinClasse, e: EnteteBulletin, b: BulletinEleve) {
        val utile = LARGEUR - 2 * MARGE
        val titre = PdfTableau.peinture(18f, true, MARINE)
        val gros = PdfTableau.peinture(12f, true)
        val normal = PdfTableau.peinture(10f)
        val gras = PdfTableau.peinture(10f, true)
        val petit = PdfTableau.peinture(9f, false, GRIS)
        val enteteTable = PdfTableau.peinture(9f, true, MARINE)
        val trait = Paint().apply { color = TRAIT; strokeWidth = 0.7f }
        val fond = Paint().apply { style = Paint.Style.FILL; color = FOND_ENTETE }

        fun centre(texte: String, y: Float, p: Paint) =
            c.drawText(texte, (LARGEUR - p.measureText(texte)) / 2f, y, p)

        // En-tête de l'établissement
        var y = MARGE + 14f
        if (e.etablissement.isNotBlank()) {
            centre(PdfTableau.ajuster(e.etablissement.uppercase(), utile, gras), y, gras)
            y += 22f
        }
        centre("BULLETIN DE NOTES", y + 4f, titre)
        y += 26f
        centre("${e.libellePeriode} · Année scolaire ${e.anneeScolaire}", y, normal)
        y += 24f

        // Élève
        c.drawText(PdfTableau.ajuster("${b.nom} ${b.prenom}".trim(), utile * 0.65f, gros), MARGE, y, gros)
        val classeTexte = "Classe : ${e.nomClasse}"
        c.drawText(classeTexte, MARGE + utile - normal.measureText(classeTexte), y, normal)
        y += 15f
        if (b.matricule.isNotBlank()) c.drawText("Matricule : ${b.matricule}", MARGE, y, petit)
        val effectif = "Effectif : ${classe.bulletins.size}"
        c.drawText(effectif, MARGE + utile - petit.measureText(effectif), y, petit)
        y += 16f

        // Tableau des matières
        val poids = floatArrayOf(3.0f, 2.3f, 0.8f, 1.1f, 1.3f, 1.2f, 1.9f)
        val titres = listOf("Matière", "Professeur", "Coef.", "Moy. /20", "Moy. × coef.", "Rang", "Appréciation")
        val somme = poids.sum()
        val largeurs = poids.map { utile * it / somme }
        val bas = HAUTEUR - MARGE - 190f
        val nbLignes = b.lignes.size + 1
        val hauteurLigne = ((bas - y - 24f) / nbLignes).coerceIn(14f, 22f)

        c.drawRect(MARGE, y, MARGE + utile, y + 24f, fond)
        var x = MARGE
        titres.forEachIndexed { k, t ->
            val px = if (k < 2) x + 4f else x + (largeurs[k] - enteteTable.measureText(t)) / 2f
            c.drawText(PdfTableau.ajuster(t, largeurs[k] - 6f, enteteTable), px, y + 15f, enteteTable)
            x += largeurs[k]
        }
        y += 24f
        c.drawLine(MARGE, y, MARGE + utile, y, trait)

        fun ligne(valeurs: List<String>, p: Paint, couleurMoyenne: Int) {
            var cx = MARGE
            valeurs.forEachIndexed { k, v ->
                val police = if (k == 3) PdfTableau.peinture(p.textSize, true, couleurMoyenne) else p
                val texte = PdfTableau.ajuster(v, largeurs[k] - 8f, police)
                val px = if (k < 2) cx + 4f else cx + (largeurs[k] - police.measureText(texte)) / 2f
                c.drawText(texte, px, y + hauteurLigne - 5f, police)
                cx += largeurs[k]
            }
            y += hauteurLigne
            c.drawLine(MARGE, y, MARGE + utile, y, trait)
        }

        b.lignes.forEach { l ->
            val couleur = when {
                l.moyenne == null -> Color.BLACK
                l.moyenne < 10.0 -> Color.parseColor("#C62828")
                l.moyenne >= 12.0 -> Color.parseColor("#1B7F3B")
                else -> Color.BLACK
            }
            ligne(
                listOf(
                    l.matiere, l.professeur, l.coefficient.toString(), formaterMoyenne(l.moyenne),
                    l.points?.let { formaterMoyenne(it) } ?: "—",
                    if (l.rang == null) "—" else "${formaterRang(l.rang)}/${l.effectif}",
                    l.appreciation
                ),
                normal, couleur
            )
        }
        ligne(
            listOf(
                "TOTAL", "", b.totalCoefficients.toString(), "",
                b.totalPoints?.let { formaterMoyenne(it) } ?: "—", "", ""
            ),
            gras, Color.BLACK
        )

        // Résultats
        y += 22f
        val moyenne = formaterMoyenne(b.moyenneGenerale)
        c.drawText("Moyenne générale : $moyenne / 20", MARGE, y, gros)
        val rang = if (b.rang == null) "—" else "${formaterRang(b.rang)} sur ${b.effectifClasse}"
        val rangTexte = "Rang : $rang"
        c.drawText(rangTexte, MARGE + utile - gros.measureText(rangTexte), y, gros)
        y += 18f
        val appreciation = BulletinCalculator.appreciation(b.moyenneGenerale)
        if (appreciation.isNotEmpty()) {
            c.drawText("Appréciation : $appreciation", MARGE, y, normal)
            y += 16f
        }
        if (classe.stats.moyenneClasse != null) {
            c.drawText(
                "Moyenne de la classe : ${formaterMoyenne(classe.stats.moyenneClasse)} · " +
                    "plus forte : ${formaterMoyenne(classe.stats.plusForte)} · plus faible : ${formaterMoyenne(classe.stats.plusFaible)}",
                MARGE, y, petit
            )
            y += 16f
        }
        if (b.moyenneAnnuelle != null) {
            c.drawText(
                "Moyenne annuelle : ${formaterMoyenne(b.moyenneAnnuelle)} / 20 · rang annuel : ${formaterRang(b.rangAnnuel)}",
                MARGE, y, gras
            )
        }

        // Signatures
        val ySignature = HAUTEUR - MARGE - 70f
        val colonne = utile / 3f
        listOf("Le professeur principal", "Le chef d'établissement", "Les parents").forEachIndexed { k, t ->
            val cx = MARGE + k * colonne
            c.drawText(t, cx, ySignature, petit)
            if (k == 0 && e.professeurPrincipal.isNotBlank()) {
                c.drawText(PdfTableau.ajuster(e.professeurPrincipal, colonne - 10f, petit), cx, ySignature + 12f, petit)
            }
            c.drawLine(cx, ySignature + 52f, cx + colonne - 16f, ySignature + 52f, trait)
        }
        c.drawText("NoteaTrick", MARGE, HAUTEUR - MARGE + 8f, petit)
    }
}
