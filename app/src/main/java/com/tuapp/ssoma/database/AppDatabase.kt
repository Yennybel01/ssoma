package com.tuapp.ssoma.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * v1: rondas, infracciones.
 * v2: agrega personas (re-identificación), trabajadores y rostros (reconocimiento facial)
 *     y las columnas persona_id, evidencia, total_personas y reporte_path.
 *
 * La migración 1 -> 2 es automática y conserva los datos. Al cambiar el esquema hay que subir
 * la versión y agregar su migración; NO usar fallbackToDestructiveMigration (borra todo).
 */
@Database(
    entities = [
        InfractionEntity::class,
        RondaEntity::class,
        PersonaEntity::class,
        TrabajadorEntity::class,
        RostroEntity::class
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun infractionDao(): InfractionDao
    abstract fun rondaDao(): RondaDao
    abstract fun personaDao(): PersonaDao
    abstract fun trabajadorDao(): TrabajadorDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ssoma_database"
                ).build().also { instance = it }
            }
    }
}
