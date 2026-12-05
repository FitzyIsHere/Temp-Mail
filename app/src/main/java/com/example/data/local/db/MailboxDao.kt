package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MailboxDao {
  @Query("SELECT * FROM mailboxes ORDER BY displayOrder DESC, createdAtMillis DESC")
  fun observeAll(): Flow<List<MailboxEntity>>

  @Query("SELECT * FROM mailboxes ORDER BY displayOrder DESC, createdAtMillis DESC")
  suspend fun getAll(): List<MailboxEntity>

  @Query("SELECT * FROM mailboxes WHERE id = :mailboxId LIMIT 1")
  suspend fun getById(mailboxId: String): MailboxEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertOrReplace(entity: MailboxEntity)

  @Query("UPDATE mailboxes SET isSelected = 0")
  suspend fun clearSelected()

  @Query("UPDATE mailboxes SET isSelected = 1 WHERE id = :mailboxId")
  suspend fun markSelected(mailboxId: String)

  @Transaction
  suspend fun selectMailbox(mailboxId: String) {
    clearSelected()
    markSelected(mailboxId)
  }

  @Query("DELETE FROM mailboxes WHERE id = :mailboxId")
  suspend fun deleteById(mailboxId: String)

  @Query("DELETE FROM mailboxes WHERE id IN (:ids)")
  suspend fun deleteByIds(ids: List<String>)
}
