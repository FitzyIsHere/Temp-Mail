package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [MailboxEntity::class, EmailMessageEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class TempMailDatabase : RoomDatabase() {
  abstract fun mailboxDao(): MailboxDao

  abstract fun emailMessageDao(): EmailMessageDao

  companion object {
    private const val DATABASE_NAME = "tempmail_sessions.db"

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE email_messages ADD COLUMN providerType TEXT NOT NULL DEFAULT 'MAIL_TM'",
          )
          db.execSQL("UPDATE email_messages SET providerType = 'MOCK' WHERE isMockData = 1")
        }
      }

    @Volatile private var instance: TempMailDatabase? = null

    fun getInstance(context: Context): TempMailDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                TempMailDatabase::class.java,
                DATABASE_NAME,
              )
              .addMigrations(MIGRATION_1_2)
              .build()
              .also { instance = it }
        }
    }

    fun createInMemory(context: Context): TempMailDatabase {
      return Room.inMemoryDatabaseBuilder(
          context.applicationContext,
          TempMailDatabase::class.java,
        )
        .addMigrations(MIGRATION_1_2)
        .allowMainThreadQueries()
        .build()
    }
  }
}
