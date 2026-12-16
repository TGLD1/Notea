package com.fastek.notea.enseignant.data.pp

import com.fastek.notea.data.local.entity.TypeEtablissement
import com.fastek.notea.enseignant.domain.DetailPp
import com.fastek.notea.enseignant.domain.ElevePp
import com.fastek.notea.enseignant.domain.MatierePp
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

class FichierPpInvalideException(message: String) : Exception(message)

/** Contenu d'un fichier de classe reçu d'un professeur. */
data class FichierPpLu(
    val matiere: MatierePp,
    val classe: String,
    val anneeScolaire: String,
    val type: TypeEtablissement,
    val etablissement: String
)

/**
 * Fichier qu'un professeur envoie au professeur principal : sa matière, son coefficient et la moyenne de chaque
 * élève pour chaque période. Les notes détaillées restent chez le professeur.
 */
object FichierPp {

    const val FORMAT = "noteatrick-classe"
    const val VERSION = 1
    const val TAILLE_MAX = 2_000_000
    private const val ELEVES_MAX = 1000

    fun ecrire(
        matiere: MatierePp,
        classe: String,
        anneeScolaire: String,
        type: TypeEtablissement,
        etablissement: String
    ): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("date", LocalDate.now().toString())
        put("professeur", matiere.professeur)
        put("matiere", matiere.matiere)
        put("coefficient", matiere.coefficient)
        put("classe", classe)
        put("anneeScolaire", anneeScolaire)
        put("etablissement", etablissement)
        put("type", type.name)
        put(
            "eleves",
            JSONArray().apply {
                matiere.eleves.forEach { e ->
                    put(
                        JSONObject().apply {
                            put("nom", e.nom)
                            put("prenom", e.prenom)
                            put("matricule", e.matricule)
                            put(
                                "moyennes",
                                JSONArray().apply { e.moyennes.forEach { m -> put(m ?: JSONObject.NULL) } }
                            )
                            // Détail de chaque période : [moyenne des interrogations, devoir 1, devoir 2].
                            put(
                                "details",
                                JSONArray().apply {
                                    e.details.forEach { d ->
                                        put(
                                            JSONArray().apply {
                                                put(d.interro ?: JSONObject.NULL)
                                                put(d.devoir1 ?: JSONObject.NULL)
                                                put(d.devoir2 ?: JSONObject.NULL)
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    )
                }
            }
        )
    }.toString()

    /** Lit un fichier reçu. Lève [FichierPpInvalideException] avec un message lisible s'il n'est pas valide. */
    fun lire(contenu: String): FichierPpLu {
        if (contenu.length > TAILLE_MAX) throw FichierPpInvalideException("Ce fichier est trop volumineux.")
        try {
            val racine = JSONObject(contenu)
            if (racine.optString("format") != FORMAT) {
                throw FichierPpInvalideException("Ce fichier n'est pas un fichier de classe NoteaTrick.")
            }
            if (racine.optInt("version", 0) > VERSION) {
                throw FichierPpInvalideException(
                    "Ce fichier vient d'une version plus récente de NoteaTrick. Mets l'application à jour."
                )
            }
            val matiere = racine.getString("matiere").trim()
            if (matiere.isEmpty()) throw FichierPpInvalideException("Le fichier ne précise pas la matière.")
            val tableau = racine.getJSONArray("eleves")
            if (tableau.length() > ELEVES_MAX) throw FichierPpInvalideException("Ce fichier compte trop d'élèves.")
            val eleves = (0 until tableau.length()).map { i ->
                val o = tableau.getJSONObject(i)
                val brutes = o.optJSONArray("moyennes") ?: JSONArray()
                val detailsBruts = o.optJSONArray("details") ?: JSONArray()
                ElevePp(
                    nom = o.getString("nom").trim(),
                    prenom = o.optString("prenom", "").trim(),
                    matricule = o.optString("matricule", "").trim(),
                    moyennes = (0 until brutes.length()).map { k ->
                        if (brutes.isNull(k)) null else brutes.getDouble(k).coerceIn(0.0, 20.0)
                    },
                    details = (0 until detailsBruts.length()).map { k ->
                        val d = detailsBruts.optJSONArray(k) ?: JSONArray()
                        fun valeur(j: Int): Double? =
                            if (j >= d.length() || d.isNull(j)) null else d.getDouble(j).coerceIn(0.0, 20.0)
                        DetailPp(valeur(0), valeur(1), valeur(2))
                    }
                )
            }
            return FichierPpLu(
                matiere = MatierePp(
                    matiere = matiere,
                    professeur = racine.optString("professeur", "").trim(),
                    coefficient = racine.optInt("coefficient", 1).coerceAtLeast(1),
                    eleves = eleves
                ),
                classe = racine.optString("classe", "").trim(),
                anneeScolaire = racine.optString("anneeScolaire", "").trim(),
                type = TypeEtablissement.valueOf(racine.getString("type")),
                etablissement = racine.optString("etablissement", "").trim()
            )
        } catch (e: FichierPpInvalideException) {
            throw e
        } catch (e: JSONException) {
            throw FichierPpInvalideException("Fichier illisible.")
        } catch (e: RuntimeException) {
            throw FichierPpInvalideException("Fichier illisible.")
        }
    }
}
