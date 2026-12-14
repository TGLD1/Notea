package com.fastek.notea.enseignant.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.fastek.notea.enseignant.data.entity.ReceptionPp
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceptionPpDao {
    @Query("SELECT * FROM reception_pp WHERE classeId = :classeId ORDER BY matiere COLLATE NOCASE, id")
    fun observerReceptions(classeId: Long): Flow<List<ReceptionPp>>

    @Query("SELECT * FROM reception_pp WHERE classeId = :classeId AND cle = :cle")
    suspend fun obtenir(classeId: Long, cle: String): ReceptionPp?

    /** Remplace le fichier précédent de la même matière grâce à l'index unique (classe, matière). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enregistrer(reception: ReceptionPp): Long

    @Delete
    suspend fun supprimer(reception: ReceptionPp)

    @Query("SELECT * FROM reception_pp")
    suspend fun obtenirToutes(): List<ReceptionPp>

    @Insert
    suspend fun insererToutes(receptions: List<ReceptionPp>)

    @Query("DELETE FROM reception_pp")
    suspend fun toutSupprimer()
}
