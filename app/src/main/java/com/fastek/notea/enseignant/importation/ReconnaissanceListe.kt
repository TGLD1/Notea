package com.fastek.notea.enseignant.importation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.fastek.notea.diagnostic.Journal
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Lecture d'une liste d'élèves dans un PDF ou une photo : le texte est reconnu sur le téléphone (aucune donnée
 * n'est envoyée), puis reconstitué ligne par ligne. Le résultat est montré à l'enseignant pour vérification.
 */
object ReconnaissanceListe {

    private const val PAGES_MAX = 10
    private const val LARGEUR_PAGE_PDF = 1600
    private const val IMAGE_MAX = 25_000_000L

    /** Une ligne de texte reconnue, avec sa position pour retrouver les colonnes d'un tableau. */
    private class Fragment(val texte: String, val gauche: Int, val centreY: Int, val hauteur: Int)

    suspend fun lire(context: Context, uri: Uri, pdf: Boolean): ResultatImport = withContext(Dispatchers.IO) {
        val reconnaisseur = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val lignes = if (pdf) lirePdf(context, uri, reconnaisseur) else lireImage(context, uri, reconnaisseur)
            val texte = lignes.joinToString("\n")
            if (texte.isBlank()) {
                ResultatImport.Erreur("Aucun texte reconnu dans ce document. Essaie avec une photo bien éclairée et droite.")
            } else {
                ResultatImport.Texte(texte, reconnu = true)
            }
        } catch (e: Exception) {
            Journal.erreur("import.reconnaissance", e)
            ResultatImport.Erreur("Lecture impossible : ${e.message ?: e.javaClass.simpleName}")
        } finally {
            reconnaisseur.close()
        }
    }

    private suspend fun lireImage(context: Context, uri: Uri, r: TextRecognizer): List<String> {
        val taille = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (taille > IMAGE_MAX) throw IllegalStateException("Cette image est trop volumineuse.")
        return reconstituer(reconnaitre(r, InputImage.fromFilePath(context, uri)))
    }

    private suspend fun lirePdf(context: Context, uri: Uri, r: TextRecognizer): List<String> {
        val descripteur: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Impossible d'ouvrir le fichier.")
        val resultat = mutableListOf<String>()
        descripteur.use { d ->
            val moteur = PdfRenderer(d)
            try {
                for (numero in 0 until minOf(moteur.pageCount, PAGES_MAX)) {
                    val bitmap = rendrePage(moteur, numero)
                    try {
                        resultat.addAll(reconstituer(reconnaitre(r, InputImage.fromBitmap(bitmap, 0))))
                    } finally {
                        bitmap.recycle()
                    }
                }
            } finally {
                moteur.close()
            }
        }
        return resultat
    }

    private fun rendrePage(moteur: PdfRenderer, numero: Int): Bitmap {
        val page = moteur.openPage(numero)
        try {
            val hauteur = (page.height.toFloat() / page.width * LARGEUR_PAGE_PDF).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(LARGEUR_PAGE_PDF, hauteur, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    private suspend fun reconnaitre(r: TextRecognizer, image: InputImage): List<Fragment> =
        suspendCancellableCoroutine { suite ->
            r.process(image)
                .addOnSuccessListener { texte ->
                    val fragments = texte.textBlocks.flatMap { bloc -> bloc.lines }.mapNotNull { ligne ->
                        val cadre: Rect = ligne.boundingBox ?: return@mapNotNull null
                        Fragment(ligne.text.trim(), cadre.left, cadre.centerY(), cadre.height())
                    }
                    suite.resume(fragments)
                }
                .addOnFailureListener { suite.resumeWithException(it) }
        }

    /**
     * Regroupe les fragments situés à la même hauteur en une seule ligne (les colonnes d'un tableau sont séparées
     * par « ; »), de haut en bas.
     */
    private fun reconstituer(fragments: List<Fragment>): List<String> {
        val utiles = fragments.filter { it.texte.isNotEmpty() }.sortedBy { it.centreY }
        if (utiles.isEmpty()) return emptyList()
        val hauteurs = utiles.map { it.hauteur }.sorted()
        val tolerance = (hauteurs[hauteurs.size / 2] * 0.6f).coerceAtLeast(4f)
        val rangees = mutableListOf<MutableList<Fragment>>()
        for (f in utiles) {
            val derniere = rangees.lastOrNull()
            val repere = derniere?.map { it.centreY }?.average()
            if (derniere != null && repere != null && kotlin.math.abs(f.centreY - repere) <= tolerance) {
                derniere.add(f)
            } else {
                rangees.add(mutableListOf(f))
            }
        }
        return rangees.map { rangee -> rangee.sortedBy { it.gauche }.joinToString(";") { it.texte } }
    }
}
