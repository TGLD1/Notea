package com.fastek.notea.enseignant.domain

import com.fastek.notea.data.local.entity.TypeEtablissement
import com.fastek.notea.data.local.entity.TypeNote
import com.fastek.notea.enseignant.data.entity.Evaluation
import com.fastek.notea.enseignant.data.entity.Inscrit
import com.fastek.notea.enseignant.data.entity.NoteEleve
import com.fastek.notea.enseignant.data.entity.PeriodeClasse

/** Le détail d'une période pour un élève : moyenne des interrogations et notes des deux devoirs. */
data class DetailPp(val interro: Double?, val devoir1: Double?, val devoir2: Double?)

/**
 * Moyennes d'un élève dans une matière, une par période (indice 0 = période 1) ; null tant qu'il n'a pas de moyenne.
 * [details] porte le détail de chaque période (interrogations et devoirs) quand le professeur l'a envoyé.
 */
data class ElevePp(
    val nom: String,
    val prenom: String,
    val matricule: String,
    val moyennes: List<Double?>,
    val details: List<DetailPp> = emptyList()
)

/** Une matière telle qu'elle arrive au professeur principal : sa moyenne pour chaque élève de la classe. */
data class MatierePp(val matiere: String, val professeur: String, val coefficient: Int, val eleves: List<ElevePp>)

data class MatiereBulletin(val matiere: String, val professeur: String, val coefficient: Int, val moyenneClasse: Double?)

data class LigneBulletin(
    val matiere: String,
    val professeur: String,
    val coefficient: Int,
    val moyenne: Double?,
    /** Détail de la période : moyenne des interrogations et devoirs (null si le fichier reçu ne les contient pas). */
    val interro: Double? = null,
    val devoir1: Double? = null,
    val devoir2: Double? = null,
    /** Moyenne × coefficient, arrondie à 2 décimales. */
    val points: Double?,
    val rang: Int?,
    /** Nombre d'élèves de la classe ayant une moyenne dans cette matière. */
    val effectif: Int,
    val appreciation: String
)

data class BulletinEleve(
    val nom: String,
    val prenom: String,
    val matricule: String,
    val lignes: List<LigneBulletin>,
    val totalCoefficients: Int,
    val totalPoints: Double?,
    val moyenneGenerale: Double?,
    val rang: Int?,
    /** Nombre d'élèves ayant une moyenne générale. */
    val effectifClasse: Int,
    val moyenneAnnuelle: Double?,
    val rangAnnuel: Int?
)

data class BulletinClasse(
    val numeroPeriode: Int,
    val matieres: List<MatiereBulletin>,
    val bulletins: List<BulletinEleve>,
    val stats: StatistiquesClasse
)

/** Élèves d'un fichier reçu qui ne figurent pas dans la classe du professeur principal. */
data class Rapprochement(val rapproches: Int, val inconnus: List<String>)

/** Moyennes de chaque élève, période par période, à partir des évaluations et des notes d'une classe. */
fun moyennesParPeriode(
    inscrits: List<Inscrit>,
    periodes: List<PeriodeClasse>,
    evaluations: List<Evaluation>,
    notes: List<NoteEleve>,
    nombrePeriodes: Int
): List<ElevePp> {
    val parCle = notes.associate { (it.evaluationId to it.inscritId) to it.valeur }
    val moyennes = inscrits.map { MutableList<Double?>(nombrePeriodes) { null } }
    val details = inscrits.map { MutableList(nombrePeriodes) { DetailPp(null, null, null) } }
    for (numero in 1..nombrePeriodes) {
        val periode = periodes.firstOrNull { it.numero == numero } ?: continue
        val evaluationsPeriode = evaluations.filter { it.periodeId == periode.id }
        inscrits.forEachIndexed { i, inscrit ->
            val saisies = evaluationsPeriode.mapNotNull { ev ->
                parCle[ev.id to inscrit.id]?.let { NoteSaisie(ev.type, it) }
            }
            moyennes[i][numero - 1] = ClasseCalculator.moyenneEleve(saisies)
            val devoirs = evaluationsPeriode
                .filter { it.type == TypeNote.DEVOIR }
                .sortedWith(compareBy({ it.date }, { it.id }))
                .map { parCle[it.id to inscrit.id] }
            details[i][numero - 1] = DetailPp(
                interro = ClasseCalculator.moyenneInterro(saisies)?.let { ClasseCalculator.arrondir(it) },
                devoir1 = devoirs.getOrNull(0),
                devoir2 = devoirs.getOrNull(1)
            )
        }
    }
    return inscrits.mapIndexed { i, e -> ElevePp(e.nom, e.prenom, e.matricule, moyennes[i], details[i]) }
}

/**
 * Construction des bulletins du professeur principal : les moyennes de chaque matière (reçues des autres
 * professeurs, plus la sienne) sont rapprochées de sa liste d'élèves, puis combinées avec les coefficients.
 *
 *   moyenne générale = Σ (moyenne × coefficient) ÷ Σ coefficients des matières où l'élève a une moyenne.
 *   moyenne annuelle = règle de Notea appliquée aux moyennes générales des périodes.
 */
object BulletinCalculator {

    /** Retrouve un élève du fichier reçu : par matricule d'abord, sinon par nom. */
    private class Index(matiere: MatierePp) {
        private val parMatricule = HashMap<String, ElevePp>()
        private val parCle = HashMap<String, ElevePp>()

        init {
            matiere.eleves.forEach { e ->
                val matricule = e.matricule.trim().lowercase()
                if (matricule.isNotEmpty()) parMatricule[matricule] = e
                parCle[NomEleve.cle(e.nom, e.prenom)] = e
            }
        }

        fun trouver(identite: Identite): ElevePp? {
            val matricule = identite.matricule.trim().lowercase()
            if (matricule.isNotEmpty()) {
                val trouve = parMatricule[matricule]
                if (trouve != null) return trouve
            }
            return parCle[NomEleve.cle(identite.nom, identite.prenom)]
        }
    }

    /** Appréciation d'une moyenne sur 20. */
    fun appreciation(moyenne: Double?): String = when {
        moyenne == null -> ""
        moyenne >= 16.0 -> "Très bien"
        moyenne >= 14.0 -> "Bien"
        moyenne >= 12.0 -> "Assez bien"
        moyenne >= 10.0 -> "Passable"
        moyenne >= 8.0 -> "Insuffisant"
        moyenne >= 5.0 -> "Faible"
        else -> "Très faible"
    }

    /** Combien d'élèves du fichier [matiere] sont reconnus dans la classe, et lesquels ne le sont pas. */
    fun rapprocher(eleves: List<Identite>, matiere: MatierePp): Rapprochement {
        val cles = eleves.map { NomEleve.cle(it.nom, it.prenom) }.toSet()
        val matricules = eleves.map { it.matricule.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val inconnus = matiere.eleves.filter { e ->
            val matricule = e.matricule.trim().lowercase()
            val parMatricule = matricule.isNotEmpty() && matricule in matricules
            !parMatricule && NomEleve.cle(e.nom, e.prenom) !in cles
        }.map { "${it.nom} ${it.prenom}".trim() }
        return Rapprochement(matiere.eleves.size - inconnus.size, inconnus)
    }

    fun calculer(
        eleves: List<Identite>,
        matieresRecues: List<MatierePp>,
        numeroPeriode: Int,
        nombrePeriodes: Int,
        type: TypeEtablissement
    ): BulletinClasse {
        // Ordre du bulletin : alphabétique, la conduite en dernier.
        val matieres = matieresRecues.sortedWith(
            compareBy({ NomEleve.cle(it.matiere) == "conduite" }, { NomEleve.ordre(it.matiere) })
        )
        val index = matieres.map { Index(it) }

        /** Moyenne de chaque élève dans chaque matière pour une période : [matière][élève]. */
        fun moyennesDe(numero: Int): List<List<Double?>> = matieres.indices.map { m ->
            eleves.map { e -> index[m].trouver(e)?.moyennes?.getOrNull(numero - 1) }
        }

        fun generales(parMatiere: List<List<Double?>>): List<Double?> = eleves.indices.map { i ->
            var points = 0.0
            var coefficients = 0
            matieres.indices.forEach { m ->
                val v = parMatiere[m][i]
                if (v != null) {
                    points += v * matieres[m].coefficient
                    coefficients += matieres[m].coefficient
                }
            }
            if (coefficients == 0) null else ClasseCalculator.arrondir(points / coefficients)
        }

        val duPeriode = moyennesDe(numeroPeriode)
        val generalesPeriode = generales(duPeriode)
        val rangsGeneraux = ClasseCalculator.rangs(generalesPeriode)
        val rangsMatieres = duPeriode.map { ClasseCalculator.rangs(it) }

        val generalesParPeriode = (1..nombrePeriodes).map { generales(moyennesDe(it)) }
        val annuelles = eleves.indices.map { i ->
            ClasseCalculator.moyenneAnnuelle(type, generalesParPeriode.map { it[i] })
        }
        val rangsAnnuels = ClasseCalculator.rangs(annuelles)

        val bulletins = eleves.mapIndexed { i, e ->
            val lignes = matieres.mapIndexed { m, matiere ->
                val v = duPeriode[m][i]
                val detail = index[m].trouver(e)?.details?.getOrNull(numeroPeriode - 1)
                LigneBulletin(
                    matiere = matiere.matiere,
                    professeur = matiere.professeur,
                    coefficient = matiere.coefficient,
                    moyenne = v,
                    interro = detail?.interro,
                    devoir1 = detail?.devoir1,
                    devoir2 = detail?.devoir2,
                    points = v?.let { ClasseCalculator.arrondir(it * matiere.coefficient) },
                    rang = rangsMatieres[m][i],
                    effectif = duPeriode[m].count { it != null },
                    appreciation = appreciation(v)
                )
            }
            val notees = lignes.filter { it.moyenne != null }
            BulletinEleve(
                nom = e.nom,
                prenom = e.prenom,
                matricule = e.matricule,
                lignes = lignes,
                totalCoefficients = notees.sumOf { it.coefficient },
                totalPoints = if (notees.isEmpty()) null else ClasseCalculator.arrondir(notees.sumOf { it.points ?: 0.0 }),
                moyenneGenerale = generalesPeriode[i],
                rang = rangsGeneraux[i],
                effectifClasse = generalesPeriode.count { it != null },
                moyenneAnnuelle = annuelles[i],
                rangAnnuel = rangsAnnuels[i]
            )
        }

        val resumeMatieres = matieres.mapIndexed { m, matiere ->
            val valeurs = duPeriode[m].filterNotNull()
            MatiereBulletin(
                matiere = matiere.matiere,
                professeur = matiere.professeur,
                coefficient = matiere.coefficient,
                moyenneClasse = if (valeurs.isEmpty()) null else ClasseCalculator.arrondir(valeurs.average())
            )
        }
        return BulletinClasse(numeroPeriode, resumeMatieres, bulletins, ClasseCalculator.statistiques(generalesPeriode))
    }
}
