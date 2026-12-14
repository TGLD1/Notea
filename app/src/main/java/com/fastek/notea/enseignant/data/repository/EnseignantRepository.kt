package com.fastek.notea.enseignant.data.repository

import androidx.room.withTransaction
import com.fastek.notea.data.local.entity.TypeNote
import com.fastek.notea.enseignant.data.EnseignantDatabase
import com.fastek.notea.enseignant.data.entity.Classe
import com.fastek.notea.enseignant.data.entity.Creneau
import com.fastek.notea.enseignant.data.entity.Evaluation
import com.fastek.notea.enseignant.data.entity.Inscrit
import com.fastek.notea.enseignant.data.entity.NoteEleve
import com.fastek.notea.enseignant.data.entity.PeriodeClasse
import com.fastek.notea.enseignant.data.entity.Professeur
import com.fastek.notea.enseignant.data.entity.Rappel
import com.fastek.notea.enseignant.data.entity.ReceptionPp
import com.fastek.notea.enseignant.data.pp.FichierPp
import com.fastek.notea.enseignant.data.pp.FichierPpInvalideException
import com.fastek.notea.enseignant.domain.BulletinCalculator
import com.fastek.notea.enseignant.domain.Identite
import com.fastek.notea.enseignant.domain.MatierePp
import com.fastek.notea.enseignant.domain.NomEleve
import com.fastek.notea.enseignant.domain.moyennesParPeriode
import com.fastek.notea.enseignant.domain.EleveLu
import com.fastek.notea.enseignant.export.ClasseExport
import com.fastek.notea.enseignant.export.ClasseurExport
import com.fastek.notea.enseignant.export.EleveExport
import com.fastek.notea.enseignant.export.EvaluationExport
import com.fastek.notea.enseignant.export.PeriodeExport
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Résultat de l'ajout d'une liste d'élèves : élèves ajoutés et doublons ignorés (déjà dans la classe ou répétés dans la liste). */
data class ResultatAjout(val ajoutes: Int, val doublons: Int)

/** Résultat de la réception d'un fichier de classe envoyé par un autre professeur. */
sealed interface ResultatReception {
    data class Recu(
        val matiere: String,
        val professeur: String,
        val eleves: Int,
        val rapproches: Int,
        val remplace: Boolean,
        val avertissement: String?
    ) : ResultatReception

    data class Refuse(val message: String) : ResultatReception
}

/** Accès aux données de NoteaTrick : profil, classes, élèves, évaluations et notes. */
class EnseignantRepository(private val db: EnseignantDatabase) {

    companion object {
        /** Règle de Notea : au plus 2 devoirs par période. */
        const val MAX_DEVOIRS_PAR_PERIODE = 2
        const val NOTE_MAX = 20.0
    }

    private val professeurDao = db.professeurDao()
    private val classeDao = db.classeDao()
    private val inscritDao = db.inscritDao()
    private val periodeDao = db.periodeClasseDao()
    private val evaluationDao = db.evaluationDao()
    private val noteDao = db.noteEleveDao()
    private val creneauDao = db.creneauDao()
    private val rappelDao = db.rappelDao()
    private val receptionDao = db.receptionPpDao()

    // --- Profil -----------------------------------------------------------------------------

    fun observerProfesseur(): Flow<Professeur?> = professeurDao.observer()

    suspend fun obtenirProfesseur(): Professeur? = professeurDao.obtenir()

    suspend fun creerProfesseur(professeur: Professeur): Long = professeurDao.inserer(professeur)

    suspend fun mettreAJourProfesseur(professeur: Professeur) = professeurDao.mettreAJour(professeur)

    // --- Classes ----------------------------------------------------------------------------

    fun observerClasses(professeurId: Long): Flow<List<Classe>> = classeDao.observerClasses(professeurId)

    /** Crée la classe avec toutes ses périodes (2 semestres ou 3 trimestres). */
    suspend fun creerClasse(
        professeur: Professeur,
        nom: String,
        coefficient: Int = 1,
        pp: Boolean = false
    ): Long = db.withTransaction {
        val ordre = classeDao.obtenirClasses(professeur.id).size
        val classeId = classeDao.inserer(
            Classe(professeurId = professeur.id, nom = nom.trim(), coefficient = coefficient, ordre = ordre, pp = pp)
        )
        for (numero in 1..professeur.typeEtablissement.nombrePeriodes) {
            periodeDao.inserer(PeriodeClasse(classeId = classeId, numero = numero))
        }
        classeId
    }

    /** Crée une classe pour le professeur enregistré : le profil est relu en base au moment de l'ajout. */
    suspend fun creerClasseDuProfesseur(nom: String, coefficient: Int = 1, pp: Boolean = false): Long = db.withTransaction {
        val professeur = professeurDao.obtenir()
            ?: throw IllegalStateException("Profil introuvable : crée d'abord ton profil.")
        creerClasse(professeur, nom, coefficient, pp)
    }

    suspend fun obtenirClasse(id: Long): Classe? = classeDao.obtenir(id)

    suspend fun mettreAJourClasse(classe: Classe) = classeDao.mettreAJour(classe)

    suspend fun supprimerClasse(classe: Classe) = classeDao.supprimer(classe)

    fun observerPeriodes(classeId: Long): Flow<List<PeriodeClasse>> = periodeDao.observerPeriodes(classeId)

    suspend fun terminerPeriode(periode: PeriodeClasse, terminee: Boolean) =
        periodeDao.mettreAJour(periode.copy(terminee = terminee))

    // --- Élèves -----------------------------------------------------------------------------

    fun observerInscrits(classeId: Long): Flow<List<Inscrit>> = inscritDao.observerInscrits(classeId)

    fun observerNombreEleves(): Flow<Int> = inscritDao.observerNombre()

    private fun identite(inscrit: Inscrit) = Identite(inscrit.nom, inscrit.prenom, inscrit.matricule)

    /** Ajoute un élève ; retourne son identifiant, ou null si un élève de la classe porte déjà ce nom. */
    suspend fun ajouterInscrit(classeId: Long, nom: String, prenom: String, matricule: String = ""): Long? =
        db.withTransaction {
            val candidat = Identite(nom.trim(), prenom.trim(), matricule.trim())
            val existants = inscritDao.obtenirInscrits(classeId).map { identite(it) }
            if (NomEleve.trouverDoublon(candidat, existants) != null) {
                null
            } else {
                inscritDao.inserer(
                    Inscrit(classeId = classeId, nom = candidat.nom, prenom = candidat.prenom, matricule = candidat.matricule)
                )
            }
        }

    /**
     * Ajoute une liste d'élèves lue par `ListeElevesParser`. Les élèves déjà présents dans la classe, ou répétés
     * dans la liste, sont ignorés et comptés comme doublons.
     */
    suspend fun ajouterInscrits(classeId: Long, eleves: List<EleveLu>): ResultatAjout = db.withTransaction {
        val connus = inscritDao.obtenirInscrits(classeId).map { identite(it) }.toMutableList()
        val aAjouter = mutableListOf<Inscrit>()
        var doublons = 0
        for (eleve in eleves) {
            if (eleve.nom.isBlank()) continue
            val candidat = Identite(eleve.nom.trim(), eleve.prenom.trim(), eleve.matricule.trim())
            if (NomEleve.trouverDoublon(candidat, connus) != null) {
                doublons++
            } else {
                connus.add(candidat)
                aAjouter.add(
                    Inscrit(classeId = classeId, nom = candidat.nom, prenom = candidat.prenom, matricule = candidat.matricule)
                )
            }
        }
        inscritDao.insererTous(aAjouter)
        ResultatAjout(aAjouter.size, doublons)
    }

    /** Modifie un élève ; retourne false (sans rien changer) si un autre élève de la classe porte déjà ce nom. */
    suspend fun mettreAJourInscrit(inscrit: Inscrit): Boolean = db.withTransaction {
        val candidat = Identite(inscrit.nom.trim(), inscrit.prenom.trim(), inscrit.matricule.trim())
        val autres = inscritDao.obtenirInscrits(inscrit.classeId).filter { it.id != inscrit.id }.map { identite(it) }
        if (NomEleve.trouverDoublon(candidat, autres) != null) {
            false
        } else {
            inscritDao.mettreAJour(
                inscrit.copy(nom = candidat.nom, prenom = candidat.prenom, matricule = candidat.matricule)
            )
            true
        }
    }

    suspend fun supprimerInscrit(inscrit: Inscrit) = inscritDao.supprimer(inscrit)

    // --- Évaluations et notes -----------------------------------------------------------------

    fun observerEvaluations(periodeId: Long): Flow<List<Evaluation>> = evaluationDao.observerEvaluations(periodeId)

    fun observerNotes(periodeId: Long): Flow<List<NoteEleve>> = noteDao.observerNotesPeriode(periodeId)

    fun observerEvaluationsClasse(classeId: Long): Flow<List<Evaluation>> = evaluationDao.observerEvaluationsClasse(classeId)

    fun observerNotesClasse(classeId: Long): Flow<List<NoteEleve>> = noteDao.observerNotesClasse(classeId)

    /**
     * Ajoute une évaluation à une période. Retourne son identifiant, ou null si la période
     * compte déjà 2 devoirs.
     */
    suspend fun ajouterEvaluation(
        periode: PeriodeClasse,
        type: TypeNote,
        intitule: String,
        date: LocalDate = LocalDate.now()
    ): Long? = db.withTransaction {
        if (type == TypeNote.DEVOIR &&
            evaluationDao.compterParType(periode.id, TypeNote.DEVOIR) >= MAX_DEVOIRS_PAR_PERIODE
        ) {
            null
        } else {
            evaluationDao.inserer(
                Evaluation(classeId = periode.classeId, periodeId = periode.id, type = type, intitule = intitule.trim(), date = date)
            )
        }
    }

    suspend fun mettreAJourEvaluation(evaluation: Evaluation) = evaluationDao.mettreAJour(evaluation)

    suspend fun supprimerEvaluation(evaluation: Evaluation) = evaluationDao.supprimer(evaluation)

    /**
     * Enregistre la note d'un élève à une évaluation. Une valeur nulle vide la case (élève absent :
     * ni pénalisé ni compté). Retourne false si la valeur n'est pas comprise entre 0 et 20.
     */
    suspend fun saisirNote(evaluationId: Long, inscritId: Long, valeur: Double?): Boolean {
        if (valeur == null) {
            noteDao.effacer(evaluationId, inscritId)
            return true
        }
        if (valeur.isNaN() || valeur < 0.0 || valeur > NOTE_MAX) return false
        noteDao.enregistrer(NoteEleve(evaluationId = evaluationId, inscritId = inscritId, valeur = valeur))
        return true
    }

    // --- Emploi du temps et rappels -----------------------------------------------------------

    fun observerCreneaux(): Flow<List<Creneau>> = creneauDao.observerTous()

    fun observerRappels(): Flow<List<Rappel>> = rappelDao.observerTous()

    suspend fun obtenirCreneaux(): List<Creneau> = creneauDao.obtenirTous()

    suspend fun obtenirCreneau(id: Long): Creneau? = creneauDao.obtenir(id)

    suspend fun creerCreneau(creneau: Creneau): Long = creneauDao.inserer(creneau)

    suspend fun mettreAJourCreneau(creneau: Creneau) = creneauDao.mettreAJour(creneau)

    /** Supprime le cours et ses rappels ; retourne les identifiants des rappels supprimés (pour couper leurs alarmes). */
    suspend fun supprimerCreneau(creneau: Creneau): List<Long> = db.withTransaction {
        val ids = rappelDao.obtenirDuCreneau(creneau.id).map { it.id }
        creneauDao.supprimer(creneau)
        ids
    }

    suspend fun rappelsDuCreneau(creneauId: Long): List<Rappel> = rappelDao.obtenirDuCreneau(creneauId)

    suspend fun obtenirRappel(id: Long): Rappel? = rappelDao.obtenir(id)

    suspend fun creerRappel(rappel: Rappel): Long = rappelDao.inserer(rappel)

    suspend fun mettreAJourRappel(rappel: Rappel) = rappelDao.mettreAJour(rappel)

    suspend fun supprimerRappel(rappel: Rappel) = rappelDao.supprimer(rappel)

    // --- Nouvelle année scolaire ----------------------------------------------------------------

    /**
     * Efface les données de l'année écoulée et passe le profil à [nouvelleAnnee].
     * Avec [garderClasses], les classes (noms, coefficients), l'emploi du temps et les rappels sont conservés ;
     * seuls les élèves, les évaluations et les notes sont effacés. Sinon tout est effacé sauf le profil.
     * Retourne les identifiants des rappels supprimés, pour couper leurs alarmes.
     */
    suspend fun nouvelleAnnee(professeur: Professeur, nouvelleAnnee: String, garderClasses: Boolean): List<Long> =
        db.withTransaction {
            val rappelsSupprimes = if (garderClasses) emptyList() else db.rappelDao().obtenirTous().map { it.id }
            if (garderClasses) {
                receptionDao.toutSupprimer()
                inscritDao.toutSupprimer()
                evaluationDao.toutSupprimer()
                periodeDao.reinitialiserTerminees()
            } else {
                classeDao.toutSupprimer()
            }
            professeurDao.mettreAJour(professeur.copy(anneeScolaire = nouvelleAnnee))
            rappelsSupprimes
        }

    // --- Mode professeur principal ------------------------------------------------------------

    fun observerReceptions(classeId: Long): Flow<List<ReceptionPp>> = receptionDao.observerReceptions(classeId)

    suspend fun supprimerReception(reception: ReceptionPp) = receptionDao.supprimer(reception)

    /** La matière du professeur dans une classe : moyenne de chaque élève, période par période. */
    suspend fun matiereDeLaClasse(classe: Classe): MatierePp? {
        val professeur = professeurDao.obtenir() ?: return null
        return MatierePp(
            matiere = professeur.matiere,
            professeur = "${professeur.prenom} ${professeur.nom}".trim(),
            coefficient = classe.coefficient,
            eleves = moyennesParPeriode(
                inscrits = inscritDao.obtenirInscrits(classe.id),
                periodes = periodeDao.obtenirPeriodes(classe.id),
                evaluations = evaluationDao.obtenirEvaluationsClasse(classe.id),
                notes = noteDao.obtenirNotesClasse(classe.id),
                nombrePeriodes = professeur.typeEtablissement.nombrePeriodes
            )
        )
    }

    /** Fichier à envoyer au professeur principal de la classe (contenu JSON), ou null si le profil est introuvable. */
    suspend fun preparerFichierPp(classe: Classe): String? {
        val professeur = professeurDao.obtenir() ?: return null
        val matiere = matiereDeLaClasse(classe) ?: return null
        return FichierPp.ecrire(matiere, classe.nom, professeur.anneeScolaire, professeur.typeEtablissement, professeur.etablissement)
    }

    /** Enregistre le fichier de classe d'un autre professeur ; un nouveau fichier de la même matière remplace l'ancien. */
    suspend fun recevoirFichierPp(classeId: Long, contenu: String): ResultatReception {
        val professeur = professeurDao.obtenir()
            ?: return ResultatReception.Refuse("Profil introuvable : crée d'abord ton profil.")
        val fichier = try {
            FichierPp.lire(contenu)
        } catch (e: FichierPpInvalideException) {
            return ResultatReception.Refuse(e.message ?: "Fichier illisible.")
        }
        if (fichier.type != professeur.typeEtablissement) {
            return ResultatReception.Refuse(
                "Ce fichier est découpé en ${fichier.type.nomPeriode.lowercase()}s, ta classe en " +
                    "${professeur.typeEtablissement.nomPeriode.lowercase()}s : les moyennes ne peuvent pas être réunies."
            )
        }
        val inscrits = inscritDao.obtenirInscrits(classeId)
        if (inscrits.isEmpty()) {
            return ResultatReception.Refuse("Ajoute d'abord les élèves de la classe : le bulletin se construit sur ta liste.")
        }
        val matiere = fichier.matiere
        val cle = NomEleve.cle(matiere.matiere)
        val remplace = receptionDao.obtenir(classeId, cle) != null
        receptionDao.enregistrer(
            ReceptionPp(
                classeId = classeId,
                cle = cle,
                matiere = matiere.matiere,
                professeur = matiere.professeur,
                coefficient = matiere.coefficient,
                recuLe = System.currentTimeMillis(),
                contenu = contenu
            )
        )
        val rapprochement = BulletinCalculator.rapprocher(inscrits.map { identite(it) }, matiere)
        val avertissements = mutableListOf<String>()
        if (cle == NomEleve.cle(professeur.matiere)) {
            avertissements.add("Cette matière est aussi la tienne : ce fichier remplace tes propres notes dans le bulletin.")
        }
        if (fichier.anneeScolaire.isNotBlank() && fichier.anneeScolaire != professeur.anneeScolaire) {
            avertissements.add("Ce fichier est de l'année scolaire ${fichier.anneeScolaire}.")
        }
        if (rapprochement.inconnus.isNotEmpty()) {
            avertissements.add(
                pluriel(rapprochement.inconnus.size, "élève") + " du fichier ne figure pas dans ta classe : " +
                    rapprochement.inconnus.take(3).joinToString(", ") +
                    if (rapprochement.inconnus.size > 3) "…" else ""
            )
        }
        return ResultatReception.Recu(
            matiere = matiere.matiere,
            professeur = matiere.professeur,
            eleves = matiere.eleves.size,
            rapproches = rapprochement.rapproches,
            remplace = remplace,
            avertissement = avertissements.takeIf { it.isNotEmpty() }?.joinToString("\n")
        )
    }

    private fun pluriel(nombre: Int, mot: String): String = "$nombre $mot" + if (nombre > 1) "s" else ""

    // --- Export -----------------------------------------------------------------------------

    /** Rassemble les données des classes demandées (toutes si [classeIds] est nul) pour le classeur Excel. */
    suspend fun preparerExport(professeur: Professeur, classeIds: Set<Long>? = null): ClasseurExport {
        val classes = classeDao.obtenirClasses(professeur.id)
            .filter { classeIds == null || it.id in classeIds }
            .map { classe ->
                val periodes = periodeDao.obtenirPeriodes(classe.id)
                val evaluations = evaluationDao.obtenirEvaluationsClasse(classe.id)
                val notes = noteDao.obtenirNotesClasse(classe.id)
                    .groupBy { it.evaluationId }
                    .mapValues { (_, liste) -> liste.associate { it.inscritId to it.valeur } }
                ClasseExport(
                    nom = classe.nom,
                    coefficient = classe.coefficient,
                    eleves = inscritDao.obtenirInscrits(classe.id)
                        .map { EleveExport(it.id, it.nom, it.prenom, it.matricule) },
                    periodes = periodes.map { p ->
                        PeriodeExport(
                            numero = p.numero,
                            evaluations = evaluations.filter { it.periodeId == p.id }
                                .map { EvaluationExport(it.id, it.type, it.intitule) }
                        )
                    },
                    notes = notes
                )
            }
        return ClasseurExport(
            professeur = "${professeur.prenom} ${professeur.nom}".trim(),
            matiere = professeur.matiere,
            type = professeur.typeEtablissement,
            anneeScolaire = professeur.anneeScolaire,
            etablissement = professeur.etablissement,
            classes = classes
        )
    }
}
