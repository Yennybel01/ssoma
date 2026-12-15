package com.tuapp.ssoma.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [InfractionEntity::class, RondaEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun infractionDao(): InfractionDao
    abstract fun rondaDao(): RondaDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: android.content.Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ssoma_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
            }
        }
    }
}