package com.fastek.notea.enseignant.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Fichier de classe reçu d'un autre professeur par le professeur principal : une matière par classe
 * (un nouveau fichier de la même matière remplace le précédent). [contenu] est le fichier tel que reçu.
 */
@Entity(
    tableName = "reception_pp",
    foreignKeys = [
        ForeignKey(
            entity = Classe::class,
            parentColumns = ["id"],
            childColumns = ["classeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["classeId", "cle"], unique = true)]
)
data class ReceptionPp(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val classeId: Long,
    /** Nom de la matière normalisé : sert à reconnaître la même matière d'un fichier à l'autre. */
    val cle: String,
    val matiere: String,
    val professeur: String,
    val coefficient: Int,
    val recuLe: Long,
    val contenu: String
)
