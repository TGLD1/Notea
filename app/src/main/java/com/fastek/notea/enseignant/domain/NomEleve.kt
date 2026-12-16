package com.fastek.notea.enseignant.domain

import java.text.Normalizer

/** Identité d'un élève, telle qu'elle sert à repérer les doublons et à rapprocher des listes. */
data class Identite(val nom: String, val prenom: String, val matricule: String = "")

/**
 * Comparaison des noms d'élèves : sans tenir compte des accents, des majuscules, de la ponctuation,
 * des espaces en trop ni de l'ordre des mots (« DOSSOU Jean-Marc » = « Jean Marc dossou »).
 */
object NomEleve {

    private val MARQUES = Regex("\\p{M}+")
    private val SEPARATEURS = Regex("[^\\p{L}\\p{N}]+")

    /** Clé de comparaison d'un nom : mots normalisés, triés et séparés par un espace. */
    fun cle(nom: String, prenom: String = ""): String {
        val brut = Normalizer.normalize("$nom $prenom", Normalizer.Form.NFD)
            .replace(MARQUES, "")
            .lowercase()
        return brut.split(SEPARATEURS).filter { it.isNotEmpty() }.sorted().joinToString(" ")
    }

    /**
     * Deux identités désignent la même personne si elles ont le même nom ; quand les deux ont un matricule,
     * le matricule tranche (deux homonymes de matricules différents ne sont pas des doublons).
     */
    fun memePersonne(a: Identite, b: Identite): Boolean {
        val matriculeA = a.matricule.trim()
        val matriculeB = b.matricule.trim()
        if (matriculeA.isNotEmpty() && matriculeB.isNotEmpty()) {
            return matriculeA.equals(matriculeB, ignoreCase = true)
        }
        return cle(a.nom, a.prenom) == cle(b.nom, b.prenom)
    }

    /** Texte sans accents ni majuscules, pour trier des intitulés dans l'ordre alphabétique. */
    fun ordre(texte: String): String =
        Normalizer.normalize(texte.trim(), Normalizer.Form.NFD).replace(MARQUES, "").lowercase()

    /** Première identité de [existants] qui désigne la même personne que [candidat], ou null. */
    fun trouverDoublon(candidat: Identite, existants: List<Identite>): Identite? =
        existants.firstOrNull { memePersonne(candidat, it) }

    /** Nombre de [candidats] à ignorer : déjà présents dans [existants], ou répétés plus haut dans la liste. */
    fun compterDoublons(candidats: List<Identite>, existants: List<Identite>): Int {
        val connus = existants.toMutableList()
        var doublons = 0
        for (candidat in candidats) {
            if (trouverDoublon(candidat, connus) != null) doublons++ else connus.add(candidat)
        }
        return doublons
    }
}
