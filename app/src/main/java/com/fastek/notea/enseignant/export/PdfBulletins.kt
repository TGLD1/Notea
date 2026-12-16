package com.fastek.notea.enseignant.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.fastek.notea.enseignant.domain.BulletinClasse
import com.fastek.notea.enseignant.domain.BulletinEleve
import com.fastek.notea.enseignant.ui.formaterRang
import java.io.OutputStream
import java.util.Locale

/** Informations communes à tous les bulletins d'une classe. */
data class EnteteBulletin(
    val etablissement: String,
    val anneeScolaire: String,
    val nomClasse: String,
    /** « Semestre 1 », « Trimestre 2 »… */
    val libellePeriode: String,
    /** « Sem. » ou « Trim. ». */
    val abreviationPeriode: String,
    val professeurPrincipal: String
)

/**
 * Bulletins de notes d'une classe, dans la mise en page du bulletin de Notea : une page A4 par élève, dans l'ordre
 * de la liste de classe. Les rangs, la moyenne de classe et les moyennes extrêmes, que Notea laisse à remplir à la
 * main, sont ici renseignés.
 */
object PdfBulletins {

    private const val LARGEUR = 595
    private const val HAUTEUR = 842
    private const val G = 30.4f
    private const val D = 567.9f
    private const val POINTS = "........"

    private val MARINE = Color.parseColor("#1E2338")
    private val TRAIT = Color.parseColor("#4B5263")
    private val GRIS = Color.parseColor("#5A6072")
    private val FOND_TOTAL = Color.parseColor("#ECEEF3")

    // Largeurs relatives des neuf colonnes du tableau (celles du bulletin de Notea).
    private val COLONNES = floatArrayOf(186f, 46f, 85f, 71f, 70f, 70f, 78f, 61f, 164f)
    private val TITRES = listOf(
        "Disciplines", "Coef", "Moy. interro.", "Devoir 1", "Devoir 2", "Moy/20", "Moy Coef.", "Rang", "Appréciation"
    )

    fun ecrire(classe: BulletinClasse, entete: EnteteBulletin, sortie: OutputStream) {
        val doc = PdfDocument()
        try {
            if (classe.bulletins.isEmpty()) {
                doc.finishPage(doc.startPage(PdfDocument.PageInfo.Builder(LARGEUR, HAUTEUR, 1).create()))
            }
            classe.bulletins.forEachIndexed { i, b ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(LARGEUR, HAUTEUR, i + 1).create())
                dessiner(page.canvas, classe, entete, b)
                doc.finishPage(page)
            }
            doc.writeTo(sortie)
        } finally {
            doc.close()
        }
    }

    private fun peindre(taille: Float, gras: Boolean = false, couleur: Int = Color.BLACK, italique: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = taille
            color = couleur
            typeface = Typeface.create(
                Typeface.SANS_SERIF,
                when {
                    gras && italique -> Typeface.BOLD_ITALIC
                    gras -> Typeface.BOLD
                    italique -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
            )
        }

    private fun deux(v: Double?): String = if (v == null) "" else String.format(Locale.US, "%.2f", v)

    /** Une note comme sur le bulletin de Notea : « 14 » si elle est entière, « 14.5 » sinon. */
    private fun note(v: Double?): String = when {
        v == null -> ""
        Math.abs(v - Math.rint(v)) < 0.005 -> Math.rint(v).toInt().toString()
        else -> String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
    }

    private fun ouPoints(texte: String): String = texte.ifBlank { POINTS }

    private fun dessiner(c: Canvas, classe: BulletinClasse, e: EnteteBulletin, b: BulletinEleve) {
        val trait = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TRAIT; style = Paint.Style.STROKE; strokeWidth = 0.7f }
        val pointille = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8A90A0"); style = Paint.Style.STROKE; strokeWidth = 0.6f
            pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
        }
        val fond = Paint().apply { style = Paint.Style.FILL }
        val etiquette = peindre(7.5f, true, GRIS)
        val valeur = peindre(9.5f)
        val blancGras = peindre(8f, true, Color.WHITE)

        fun plein(x1: Float, y1: Float, x2: Float, y2: Float, couleur: Int) {
            fond.color = couleur
            c.drawRect(x1, y1, x2, y2, fond)
        }
        fun ligneH(y: Float, x1: Float, x2: Float) = c.drawLine(x1, y, x2, y, trait)
        fun ligneV(x: Float, y1: Float, y2: Float) = c.drawLine(x, y1, x, y2, trait)
        fun cadre(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawRect(x1, y1, x2, y2, trait)
        fun centre(texte: String, x1: Float, x2: Float, y: Float, p: Paint) =
            c.drawText(texte, (x1 + x2 - p.measureText(texte)) / 2f, y, p)
        fun case(x: Float, y: Float) = c.drawRect(x, y - 6.5f, x + 7f, y + 0.5f, trait)

        // --- Titre et établissement
        plein(G, 29.7f, D, 52.4f, MARINE)
        centre("BULLETIN DE NOTES", G, D, 44.2f, peindre(11f, true, Color.WHITE))
        c.drawText("Établissement :", G, 70f, peindre(9f, true))
        c.drawLine(112f, 72.5f, D, 72.5f, pointille)
        if (e.etablissement.isNotBlank()) {
            c.drawText(PdfTableau.ajuster(e.etablissement, D - 118f, valeur), 116f, 70f, valeur)
        }

        // --- Fiche de l'élève
        val haut = 82f
        val xv1 = 295.5f
        val xv2 = 487f
        cadre(G, haut, D, 187f)
        ligneV(xv1, haut, 187f)
        ligneV(xv2, haut, 160f)
        ligneH(108f, G, xv2)
        ligneH(134f, G, xv2)
        ligneH(160f, G, D)
        val rangees = listOf(95f, 121f, 147f)
        val gauche = listOf(
            "Matricule :" to ouPoints(b.matricule),
            "Nom :" to b.nom,
            "Prénoms :" to b.prenom
        )
        gauche.forEachIndexed { i, (nom, texte) ->
            c.drawText(nom, G + 5f, rangees[i] + 2.6f, etiquette)
            c.drawText(PdfTableau.ajuster(texte, xv1 - G - 105f, valeur), G + 100f, rangees[i] + 3.4f, valeur)
        }
        c.drawText("Date et lieu naiss. :", G + 5f, 173.5f + 2.6f, etiquette)
        c.drawText(POINTS, G + 100f, 173.5f + 3.4f, valeur)

        val xd = xv1 + 6.5f
        c.drawText("Année scolaire :", xd, 97.6f, etiquette)
        c.drawText(e.anneeScolaire, 384f, 98.4f, valeur)
        c.drawText("Classe :", xd, 123.6f, etiquette)
        c.drawText(PdfTableau.ajuster(e.nomClasse, 50f, valeur), 342f, 124.4f, valeur)
        c.drawText("Eff. :", 397f, 123.6f, etiquette)
        c.drawText(classe.bulletins.size.toString(), 436.5f, 124.4f, valeur)
        c.drawText(e.abreviationPeriode, xd, 149.6f, etiquette)
        c.drawText(classe.numeroPeriode.toString(), 342f, 150.4f, valeur)
        c.drawText("EPS :", 403.5f, 149.6f, etiquette)
        c.drawText(POINTS, 436.5f, 150.4f, valeur)
        val petitTexte = peindre(8f)
        c.drawText("Redoublant :", xd, 169f, etiquette)
        c.drawText("Oui", 386.7f, 169f, petitTexte)
        case(409f, 169f)
        c.drawText("Non", 427f, 169f, petitTexte)
        case(446f, 169f)
        c.drawText("Abandon :", xd, 181f, etiquette)
        c.drawText("Oui", 386.7f, 181f, petitTexte)
        case(409f, 181f)
        c.drawText("Non", 427f, 181f, petitTexte)
        case(446f, 181f)

        // --- Tableau des disciplines
        val largeurTotale = D - G
        val somme = COLONNES.sum()
        val xs = FloatArray(COLONNES.size + 1)
        COLONNES.forEachIndexed { i, p -> xs[i + 1] = xs[i] + largeurTotale * p / somme }
        for (i in xs.indices) xs[i] += G

        val annuelle = b.moyenneAnnuelle != null
        val hauteurBilan = 66.6f + if (annuelle) 18f else 0f
        val enTete = 24.5f
        val hauteurTotal = 22f
        val hautTable = 198.5f
        val nbLignes = b.lignes.size.coerceAtLeast(1)
        val reserve = 13.6f + 23f + hauteurBilan + 11.7f + 129f
        val hauteurLigne = ((805f - hautTable - enTete - hauteurTotal - reserve) / nbLignes).coerceIn(15f, 26.1f)

        plein(G, hautTable, D, hautTable + enTete, MARINE)
        TITRES.forEachIndexed { i, t ->
            centre(PdfTableau.ajuster(t, xs[i + 1] - xs[i] - 4f, blancGras), xs[i], xs[i + 1], hautTable + 15.4f, blancGras)
        }

        val discipline = peindre(8.5f, true)
        val cellule = peindre(9f)
        val appreciation = peindre(8.5f)
        var y = hautTable + enTete
        b.lignes.forEach { l ->
            val sansDetail = l.interro == null && l.devoir1 == null && l.devoir2 == null
            val base = y + hauteurLigne / 2f + 3.2f
            c.drawText(PdfTableau.ajuster(l.matiere.uppercase(), xs[1] - xs[0] - 12f, discipline), G + 7f, base, discipline)
            centre(l.coefficient.toString(), xs[1], xs[2], base, cellule)
            centre(note(l.interro), xs[2], xs[3], base, cellule)
            centre(note(l.devoir1), xs[3], xs[4], base, cellule)
            centre(note(l.devoir2), xs[4], xs[5], base, cellule)
            centre(deux(l.moyenne), xs[5], xs[6], base, cellule)
            centre(deux(l.points), xs[6], xs[7], base, cellule)
            if (l.rang != null) centre(formaterRang(l.rang), xs[7], xs[8], base, cellule)
            centre(l.appreciation, xs[8], xs[9], base, appreciation)
            // Une matière sans détail (la conduite, par exemple) fusionne les trois colonnes de notes.
            for (k in 1..8) {
                if (sansDetail && (k == 3 || k == 4)) continue
                ligneV(xs[k], y, y + hauteurLigne)
            }
            y += hauteurLigne
            ligneH(y, G, D)
        }
        // Total
        plein(G, y, D, y + hauteurTotal, FOND_TOTAL)
        val gras = peindre(9f, true)
        val baseTotal = y + hauteurTotal / 2f + 3.2f
        c.drawText("TOTAL", G + 7f, baseTotal, gras)
        centre(b.totalCoefficients.toString(), xs[1], xs[2], baseTotal, gras)
        centre(deux(b.totalPoints), xs[6], xs[7], baseTotal, gras)
        ligneH(y + hauteurTotal, G, D)
        ligneV(G, hautTable + enTete, y + hauteurTotal)
        ligneV(D, hautTable + enTete, y + hauteurTotal)
        y += hauteurTotal

        // --- Bilan et sanction
        val yb = y + 13.6f
        val droiteBilan = 331.8f
        plein(G, yb, droiteBilan, yb + 23f, MARINE)
        centre("BILAN", G, droiteBilan, yb + 15f, peindre(9.5f, true, Color.WHITE))
        cadre(G, yb + 23f, droiteBilan, yb + 23f + hauteurBilan)
        val ligneBilan = { n: Int -> yb + 23f + 13.6f + n * 18.1f + 3.5f }
        val valeurGrasse = peindre(9.5f, true)
        val libelle = "Moy. ${e.libellePeriode} :"
        c.drawText(libelle, 40.3f, ligneBilan(0), etiquette)
        c.drawText(ouPoints(deux(b.moyenneGenerale)), 148.7f, ligneBilan(0) + 0.8f, peindre(12f, true))
        c.drawText("Rang :", 205f, ligneBilan(0), etiquette)
        val rang = if (b.rang == null) POINTS else formaterRang(b.rang) + " / " + b.effectifClasse
        c.drawText(rang, 278f, ligneBilan(0), valeurGrasse)
        c.drawText("Plus forte Moy. :", 40.3f, ligneBilan(1), etiquette)
        c.drawText(ouPoints(deux(classe.stats.plusForte)), 148.7f, ligneBilan(1), valeurGrasse)
        c.drawText("Moy. Classe :", 205f, ligneBilan(1), etiquette)
        c.drawText(ouPoints(deux(classe.stats.moyenneClasse)), 278f, ligneBilan(1), valeurGrasse)
        c.drawText("Plus faible Moy. :", 40.3f, ligneBilan(2), etiquette)
        c.drawText(ouPoints(deux(classe.stats.plusFaible)), 148.7f, ligneBilan(2), valeurGrasse)
        if (annuelle) {
            c.drawText("Moy. annuelle :", 40.3f, ligneBilan(3), etiquette)
            c.drawText(deux(b.moyenneAnnuelle), 148.7f, ligneBilan(3), valeurGrasse)
            c.drawText("Rang annuel :", 205f, ligneBilan(3), etiquette)
            c.drawText(formaterRang(b.rangAnnuel), 278f, ligneBilan(3), valeurGrasse)
        }
        val gaucheSanction = 341.5f
        plein(gaucheSanction, yb, D, yb + 23f, MARINE)
        centre("SANCTION", gaucheSanction, D, yb + 15f, peindre(9.5f, true, Color.WHITE))
        cadre(gaucheSanction, yb + 23f, D, yb + 23f + hauteurBilan)

        // --- Appréciation, cachet et signatures
        val yf = yb + 23f + hauteurBilan + 11.7f
        cadre(G, yf, D, yf + 129f)
        c.drawText("Appréciation", 42f, yf + 19.5f, peindre(11f, true))
        c.drawText("Cachet et signature de l'établissement", 377f, yf + 19.5f, peindre(8f, false, GRIS))
        c.drawLine(42f, yf + 42.5f, 321f, yf + 42.5f, pointille)
        c.drawLine(42f, yf + 61.5f, 321f, yf + 61.5f, pointille)
        c.drawText("Signature de l'élève / du parent", 42f, yf + 115.5f, peindre(8.5f, false, GRIS))
        c.drawText("Le Directeur", 420f, yf + 115.5f, peindre(9.5f, true, Color.BLACK, italique = true))

        // --- Pied de page
        val pied = peindre(7f, false, GRIS)
        c.drawText(
            "Généré par NoteaTrick (FASTEK) — calculs indicatifs ; se référer au bulletin officiel de l'établissement.",
            G, 819f, pied
        )
        c.drawText("Page 1", D - pied.measureText("Page 1"), 819f, pied)
    }
}
