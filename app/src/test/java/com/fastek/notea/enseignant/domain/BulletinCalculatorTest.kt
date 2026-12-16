package com.fastek.notea.enseignant.domain

import com.fastek.notea.data.local.entity.TypeEtablissement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BulletinCalculatorTest {

    private val eleves = listOf(Identite("DOSSOU", "Jean"), Identite("KPEDE", "Ama"))

    // Les fichiers reçus écrivent les noms autrement : ordre inversé, accents.
    private val maths = MatierePp(
        "Mathématiques", "M. Akpo", 2,
        listOf(
            ElevePp("Jean", "DOSSOU", "", listOf(12.0, 14.0)),
            ElevePp("kpédé", "ama", "", listOf(10.0, null))
        )
    )
    private val francais = MatierePp(
        "Français", "Mme Hounkpatin", 1,
        listOf(
            ElevePp("DOSSOU", "Jean", "", listOf(8.0, 10.0)),
            ElevePp("KPEDE", "Ama", "", listOf(14.0, 16.0))
        )
    )

    private fun calculer(periode: Int) =
        BulletinCalculator.calculer(eleves, listOf(maths, francais), periode, 2, TypeEtablissement.PUBLIC)

    @Test
    fun `moyenne generale ponderee par les coefficients`() {
        val classe = calculer(1)
        // Jean : (12 x 2 + 8) / 3 = 10,67 ; Ama : (10 x 2 + 14) / 3 = 11,33
        assertEquals(10.67, classe.bulletins[0].moyenneGenerale!!, 0.001)
        assertEquals(11.33, classe.bulletins[1].moyenneGenerale!!, 0.001)
        assertEquals(2, classe.bulletins[0].rang)
        assertEquals(1, classe.bulletins[1].rang)
        assertEquals(3, classe.bulletins[0].totalCoefficients)
        assertEquals(32.0, classe.bulletins[0].totalPoints!!, 0.001)
    }

    @Test
    fun `rang et effectif par matiere`() {
        val maths1 = calculer(1).bulletins[0].lignes.first { it.matiere == "Mathématiques" }
        assertEquals(1, maths1.rang)
        assertEquals(2, maths1.effectif)
        assertEquals(24.0, maths1.points!!, 0.001)
        assertEquals("Assez bien", maths1.appreciation)
    }

    @Test
    fun `une matiere sans moyenne n'entre pas dans la moyenne generale`() {
        val classe = calculer(2)
        // Ama n'a pas de moyenne en mathématiques au 2e semestre : seule la matière notée compte (16 / 1).
        assertEquals(16.0, classe.bulletins[1].moyenneGenerale!!, 0.001)
        assertEquals(1, classe.bulletins[1].totalCoefficients)
        val maths = classe.bulletins[1].lignes.first { it.matiere == "Mathématiques" }
        assertNull(maths.moyenne)
        assertNull(maths.rang)
    }

    @Test
    fun `moyenne annuelle publique a partir des moyennes generales des semestres`() {
        val classe = calculer(2)
        // Jean : (2 x 12,67 + 10,67) / 3 = 12,00 ; Ama : (2 x 16 + 11,33) / 3 = 14,44
        assertEquals(12.0, classe.bulletins[0].moyenneAnnuelle!!, 0.001)
        assertEquals(14.44, classe.bulletins[1].moyenneAnnuelle!!, 0.001)
        assertEquals(2, classe.bulletins[0].rangAnnuel)
        assertEquals(1, classe.bulletins[1].rangAnnuel)
    }

    @Test
    fun `un eleve absent des fichiers n'a pas de moyenne`() {
        val classe = BulletinCalculator.calculer(
            eleves + Identite("ZOUMAROU", "Idi"), listOf(maths, francais), 1, 2, TypeEtablissement.PUBLIC
        )
        assertNull(classe.bulletins[2].moyenneGenerale)
        assertNull(classe.bulletins[2].rang)
        assertEquals(2, classe.bulletins[0].effectifClasse)
    }

    @Test
    fun `rapprochement des fichiers recus`() {
        val fichier = MatierePp(
            "SVT", "M. Dah", 1,
            listOf(
                ElevePp("DOSSOU", "Jean", "", listOf(9.0)),
                ElevePp("Ama", "KPÉDÉ", "", listOf(11.0)),
                ElevePp("ZOUMAROU", "Idi", "", listOf(13.0))
            )
        )
        val r = BulletinCalculator.rapprocher(eleves, fichier)
        assertEquals(2, r.rapproches)
        assertEquals(listOf("ZOUMAROU Idi"), r.inconnus)
    }

    @Test
    fun `appreciations`() {
        assertEquals("", BulletinCalculator.appreciation(null))
        assertEquals("Très bien", BulletinCalculator.appreciation(16.0))
        assertEquals("Passable", BulletinCalculator.appreciation(10.0))
        assertEquals("Insuffisant", BulletinCalculator.appreciation(9.99))
        assertEquals("Très faible", BulletinCalculator.appreciation(2.0))
    }

    @Test
    fun `les disciplines suivent l'ordre alphabetique et la conduite vient en dernier`() {
        val conduite = MatierePp(
            "Conduite", "Surveillant", 1,
            listOf(ElevePp("DOSSOU", "Jean", "", listOf(17.0)), ElevePp("KPEDE", "Ama", "", listOf(15.0)))
        )
        val classe = BulletinCalculator.calculer(
            eleves, listOf(conduite, maths, francais), 1, 2, TypeEtablissement.PUBLIC
        )
        assertEquals(listOf("Français", "Mathématiques", "Conduite"), classe.bulletins[0].lignes.map { it.matiere })
    }

    @Test
    fun `le detail de la periode est repris sur la ligne du bulletin`() {
        val svt = MatierePp(
            "SVT", "M. Dah", 2,
            listOf(
                ElevePp("DOSSOU", "Jean", "", listOf(14.67), listOf(DetailPp(14.0, 16.0, 14.0))),
                ElevePp("KPEDE", "Ama", "", listOf(12.0), listOf(DetailPp(null, null, null)))
            )
        )
        val ligne = BulletinCalculator.calculer(eleves, listOf(svt), 1, 1, TypeEtablissement.PUBLIC)
            .bulletins[0].lignes[0]
        assertEquals(14.0, ligne.interro!!, 0.001)
        assertEquals(16.0, ligne.devoir1!!, 0.001)
        assertEquals(14.0, ligne.devoir2!!, 0.001)
        assertEquals(29.34, ligne.points!!, 0.001)
    }
}
