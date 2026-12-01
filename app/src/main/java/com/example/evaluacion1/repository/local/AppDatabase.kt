package com.example.evaluacion1.repository.local

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction

@Database(
    entities = [TicketEntity::class, CommentEntity::class, HistoryEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase(), LocalDatabase {
    abstract override fun ticketDao(): TicketDao
    abstract override fun commentDao(): CommentDao
    abstract override fun historyDao(): HistoryDao

    override suspend fun <T> transaction(block: suspend () -> T): T = this.withTransaction(block)

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "evaluacion1.db")
                .addMigrations(object : Migration(1, 2) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE tickets ADD COLUMN localDelivery TEXT")
                    }
                })
                .build()
    }
}
