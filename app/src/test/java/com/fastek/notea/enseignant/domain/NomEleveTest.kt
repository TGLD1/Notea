package com.fastek.notea.enseignant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NomEleveTest {

    @Test
    fun `la cle ignore accents majuscules ponctuation et ordre des mots`() {
        assertEquals("dossou jean marc", NomEleve.cle("DOSSOU", "Jean-Marc"))
        assertEquals(NomEleve.cle("DOSSOU", "Jean-Marc"), NomEleve.cle("jean  marc", "Dossou"))
        assertEquals("eloise kpede", NomEleve.cle("Éloïse", "KPÈDÉ"))
    }

    @Test
    fun `meme nom sans matricule est un doublon`() {
        assertTrue(NomEleve.memePersonne(Identite("DOSSOU", "Jean"), Identite("dossou", "JEAN")))
        assertFalse(NomEleve.memePersonne(Identite("DOSSOU", "Jean"), Identite("DOSSOU", "Paul")))
    }

    @Test
    fun `deux matricules differents distinguent deux homonymes`() {
        assertFalse(NomEleve.memePersonne(Identite("A", "B", "123"), Identite("A", "B", "456")))
        assertTrue(NomEleve.memePersonne(Identite("A", "B", ""), Identite("A", "B", "456")))
        assertTrue(NomEleve.memePersonne(Identite("A", "B", "123"), Identite("A", "B", "123")))
    }

    @Test
    fun `trouverDoublon retourne l'eleve deja present`() {
        val existants = listOf(Identite("KPEDE", "Ama"), Identite("DOSSOU", "Jean"))
        assertNotNull(NomEleve.trouverDoublon(Identite("Dossou", "jean"), existants))
        assertNull(NomEleve.trouverDoublon(Identite("ZOUMAROU", "Idi"), existants))
    }

    @Test
    fun `compterDoublons compte les eleves deja presents et les repetitions de la liste`() {
        val x = Identite("DOSSOU", "Jean")
        val y = Identite("KPEDE", "Ama")
        assertEquals(2, NomEleve.compterDoublons(listOf(x, y, x), listOf(y)))
        assertEquals(0, NomEleve.compterDoublons(listOf(x, y), emptyList()))
    }
}
