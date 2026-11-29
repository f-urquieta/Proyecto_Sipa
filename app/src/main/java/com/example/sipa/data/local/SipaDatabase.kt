package com.example.sipa.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [LecturaPendiente::class], version = 2, exportSchema = false)
abstract class SipaDatabase : RoomDatabase() {
    abstract fun lecturasDao(): LecturaPendienteDao

    companion object {
        @Volatile private var instancia: SipaDatabase? = null
        fun obtener(context: Context): SipaDatabase =
            instancia ?: synchronized(this) {
                instancia ?: Room.databaseBuilder(
                    context.applicationContext,
                    SipaDatabase::class.java,
                    "sipa.db"
                ).build().also { instancia = it }
            }
    }
}
