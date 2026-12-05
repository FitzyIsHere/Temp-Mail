package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class MailboxMessageCount(
  val mailboxId: String,
  val messageCount: Int,
)

@Dao
interface EmailMessageDao {
  @Query("SELECT * FROM email_messages WHERE mailboxId = :mailboxId ORDER BY receivedAtMillis DESC")
  fun observeForMailbox(mailboxId: String): Flow<List<EmailMessageEntity>>

  @Query("SELECT mailboxId, COUNT(*) AS messageCount FROM email_messages GROUP BY mailboxId")
  fun observeCounts(): Flow<List<MailboxMessageCount>>

  @Query("SELECT * FROM email_messages WHERE mailboxId = :mailboxId ORDER BY receivedAtMillis DESC")
  suspend fun getForMailbox(mailboxId: String): List<EmailMessageEntity>

  @Query("SELECT * FROM email_messages WHERE id = :emailId LIMIT 1")
  suspend fun getById(emailId: String): EmailMessageEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(messages: List<EmailMessageEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertOrReplace(message: EmailMessageEntity)

  @Query("DELETE FROM email_messages WHERE id = :emailId")
  suspend fun deleteById(emailId: String)

  @Query("UPDATE email_messages SET isRead = 1 WHERE id = :emailId")
  suspend fun markAsRead(emailId: String)
}
