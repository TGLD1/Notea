package com.fastek.notea.enseignant.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/** Une case du tableau ; [valeur] (moyenne ou note sur 20) colore le texte : rouge sous 10, vert à partir de 12. */
data class CellulePdf(val texte: String, val valeur: Double? = null)

/** Une colonne : [poids] relatif de largeur, texte aligné à gauche ou centré, en gras ou non. */
data class ColonnePdf(val titre: String, val poids: Float, val gauche: Boolean = false, val gras: Boolean = false)

data class TableauPdf(
    val titre: String,
    val sousTitres: List<String>,
    val colonnes: List<ColonnePdf>,
    val lignes: List<List<CellulePdf>>,
    /** Lignes de synthèse écrites sous le tableau (statistiques de la classe). */
    val pied: List<String> = emptyList(),
    val paysage: Boolean = true
)

/** Écrit un tableau sur des pages A4, avec l'en-tête des colonnes répété à chaque page. Sans bibliothèque externe. */
object PdfTableau {

    private const val COTE_COURT = 595
    private const val COTE_LONG = 842
    private const val MARGE = 28f
    private const val HAUTEUR_ENTETE = 30f
    private const val HAUTEUR_LIGNE = 19f
    private const val HAUTEUR_PIED = 14f

    private val MARINE = Color.parseColor("#0B2A6B")
    private val GRIS = Color.parseColor("#475069")
    private val FOND_ENTETE = Color.parseColor("#E6ECF8")
    private val FOND_ALTERNE = Color.parseColor("#F5F7FC")
    private val TRAIT = Color.parseColor("#D5DCEB")
    private val ROUGE = Color.parseColor("#C62828")
    private val VERT = Color.parseColor("#1B7F3B")

    fun peinture(taille: Float, gras: Boolean = false, couleur: Int = Color.BLACK): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = taille
            typeface = Typeface.create(Typeface.SANS_SERIF, if (gras) Typeface.BOLD else Typeface.NORMAL)
            color = couleur
        }

    /** Raccourcit un texte avec « … » pour qu'il tienne dans [largeur]. */
    fun ajuster(texte: String, largeur: Float, p: Paint): String {
        if (largeur <= 0f || p.measureText(texte) <= largeur) return texte
        val place = largeur - p.measureText("…")
        if (place <= 0f) return ""
        val n = p.breakText(texte, true, place, null)
        return texte.take(n).trimEnd() + "…"
    }

    /** Coupe un titre de colonne en deux lignes au plus. */
    private fun decouper(titre: String, largeur: Float, p: Paint): List<String> {
        if (p.measureText(titre) <= largeur) return listOf(titre)
        val mots = titre.split(' ').filter { it.isNotEmpty() }
        var premiere = ""
        var i = 0
        while (i < mots.size) {
            val essai = if (premiere.isEmpty()) mots[i] else premiere + " " + mots[i]
            if (p.measureText(essai) > largeur && premiere.isNotEmpty()) break
            premiere = essai
            i++
        }
        val reste = mots.drop(i).joinToString(" ")
        return if (reste.isEmpty()) listOf(ajuster(premiere, largeur, p))
        else listOf(ajuster(premiere, largeur, p), ajuster(reste, largeur, p))
    }

    private fun couleurValeur(v: Double?): Int = when {
        v == null -> Color.BLACK
        v < 10.0 -> ROUGE
        v >= 12.0 -> VERT
        else -> Color.BLACK
    }

    fun ecrire(t: TableauPdf, sortie: OutputStream) {
        val largeurPage = if (t.paysage) COTE_LONG else COTE_COURT
        val hauteurPage = if (t.paysage) COTE_COURT else COTE_LONG
        val utile = largeurPage - 2 * MARGE
        val bas = hauteurPage - MARGE - 16f
        val sommePoids = t.colonnes.sumOf { it.poids.toDouble() }.toFloat().coerceAtLeast(0.1f)
        val largeurs = t.colonnes.map { utile * it.poids / sommePoids }

        val debutPremiere = MARGE + 24f + t.sousTitres.size * 13f + 10f
        val debutSuite = MARGE
        val capacitePremiere = ((bas - debutPremiere - HAUTEUR_ENTETE) / HAUTEUR_LIGNE).toInt().coerceAtLeast(1)
        val capaciteSuite = ((bas - debutSuite - HAUTEUR_ENTETE) / HAUTEUR_LIGNE).toInt().coerceAtLeast(1)

        // Nombre de lignes de chaque page.
        val tailles = mutableListOf<Int>()
        var restantes = t.lignes.size
        var capacite = capacitePremiere
        do {
            val n = minOf(restantes, capacite)
            tailles.add(n)
            restantes -= n
            capacite = capaciteSuite
        } while (restantes > 0)
        val besoinPied = if (t.pied.isEmpty()) 0f else t.pied.size * HAUTEUR_PIED + 12f
        val dernierDebut = if (tailles.size == 1) debutPremiere else debutSuite
        val finDernier = dernierDebut + HAUTEUR_ENTETE + tailles.last() * HAUTEUR_LIGNE
        if (besoinPied > 0f && finDernier + besoinPied > bas) tailles.add(0)

        val titre = peinture(16f, true, MARINE)
        val sousTitre = peinture(9.5f, false, GRIS)
        val enteteTexte = peinture(8.5f, true, MARINE)
        val texte = peinture(9f)
        val gras = peinture(9f, true)
        val pied = peinture(9f, false, GRIS)
        val trait = Paint().apply { color = TRAIT; strokeWidth = 0.6f }
        val fond = Paint().apply { style = Paint.Style.FILL }

        val doc = PdfDocument()
        try {
            var indexLigne = 0
            tailles.forEachIndexed { numero, n ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(largeurPage, hauteurPage, numero + 1).create())
                val c = page.canvas
                var y = MARGE
                if (numero == 0) {
                    c.drawText(ajuster(t.titre, utile, titre), MARGE, y + 14f, titre)
                    t.sousTitres.forEachIndexed { k, ligne ->
                        c.drawText(ajuster(ligne, utile, sousTitre), MARGE, y + 28f + k * 13f, sousTitre)
                    }
                    y = debutPremiere
                }
                if (n > 0 || numero == 0) {
                    fond.color = FOND_ENTETE
                    c.drawRect(MARGE, y, MARGE + utile, y + HAUTEUR_ENTETE, fond)
                    var x = MARGE
                    t.colonnes.forEachIndexed { k, col ->
                        val lignes = decouper(col.titre, largeurs[k] - 6f, enteteTexte)
                        val haut = y + (HAUTEUR_ENTETE - lignes.size * 11f) / 2f + 9f
                        lignes.forEachIndexed { j, l ->
                            val px = if (col.gauche) x + 4f else x + (largeurs[k] - enteteTexte.measureText(l)) / 2f
                            c.drawText(l, px, haut + j * 11f, enteteTexte)
                        }
                        x += largeurs[k]
                    }
                    y += HAUTEUR_ENTETE
                    c.drawLine(MARGE, y, MARGE + utile, y, trait)
                }
                repeat(n) {
                    val ligne = t.lignes[indexLigne]
                    if (indexLigne % 2 == 1) {
                        fond.color = FOND_ALTERNE
                        c.drawRect(MARGE, y, MARGE + utile, y + HAUTEUR_LIGNE, fond)
                    }
                    var x = MARGE
                    t.colonnes.forEachIndexed { k, col ->
                        val cellule = ligne.getOrNull(k)
                        if (cellule != null && cellule.texte.isNotEmpty()) {
                            val p = (if (col.gras) gras else texte).also { it.color = couleurValeur(cellule.valeur) }
                            val ajuste = ajuster(cellule.texte, largeurs[k] - 8f, p)
                            val px = if (col.gauche) x + 4f else x + (largeurs[k] - p.measureText(ajuste)) / 2f
                            c.drawText(ajuste, px, y + HAUTEUR_LIGNE - 6f, p)
                        }
                        x += largeurs[k]
                    }
                    y += HAUTEUR_LIGNE
                    c.drawLine(MARGE, y, MARGE + utile, y, trait)
                    indexLigne++
                }
                if (numero == tailles.lastIndex) {
                    var py = y + 16f
                    t.pied.forEach { ligne ->
                        c.drawText(ajuster(ligne, utile, pied), MARGE, py, pied)
                        py += HAUTEUR_PIED
                    }
                }
                val numeroPage = "NoteaTrick · page ${numero + 1}/${tailles.size}"
                c.drawText(numeroPage, MARGE + utile - pied.measureText(numeroPage), hauteurPage - MARGE + 6f, pied)
                doc.finishPage(page)
            }
            doc.writeTo(sortie)
        } finally {
            doc.close()
        }
    }
}
