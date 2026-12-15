package com.tuapp.ssoma.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1: rondas, infracciones.
 * v2: agrega personas (re-identificación), trabajadores y rostros (reconocimiento facial)
 *     y las columnas persona_id, evidencia, total_personas y reporte_path.
 * v3: agrega puntos_recorrido y marcadores (odometría) y el estado y ubicación de cada incidencia.
 *
 * De la v1 se pasa directo a la v3 con una migración automática; la 2 -> 3 está escrita a mano
 * porque el esquema 2.json no está en el repositorio. Todas conservan los datos. Al cambiar el
 * esquema hay que subir la versión y agregar su migración; NO usar fallbackToDestructiveMigration
 * (borra todo).
 */
@Database(
    entities = [
        InfractionEntity::class,
        RondaEntity::class,
        PersonaEntity::class,
        TrabajadorEntity::class,
        RostroEntity::class,
        PuntoRecorridoEntity::class,
        MarcadorEntity::class
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 3)],
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun infractionDao(): InfractionDao
    abstract fun rondaDao(): RondaDao
    abstract fun personaDao(): PersonaDao
    abstract fun trabajadorDao(): TrabajadorDao
    abstract fun recorridoDao(): RecorridoDao

    companion object {
        private val MIGRACION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE infracciones ADD COLUMN estado TEXT NOT NULL DEFAULT 'pendiente'")
                db.execSQL("ALTER TABLE infracciones ADD COLUMN ubicacion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE infracciones ADD COLUMN punto INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE rondas ADD COLUMN lugar TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE rondas ADD COLUMN supervisor TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE rondas ADD COLUMN distancia_m REAL NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS puntos_recorrido (ronda_id INTEGER NOT NULL, " +
                        "orden INTEGER NOT NULL, x REAL NOT NULL, z REAL NOT NULL, " +
                        "PRIMARY KEY(ronda_id, orden))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS marcadores (id INTEGER NOT NULL, " +
                        "nombre TEXT NOT NULL, PRIMARY KEY(id))"
                )
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ssoma_database"
                ).addMigrations(MIGRACION_2_3).build().also { instance = it }
            }
    }
}
