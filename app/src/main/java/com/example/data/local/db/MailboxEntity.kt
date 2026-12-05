package com.example.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType

/**
 * Persisted session metadata for a temporary mailbox.
 * Passwords and JWT access tokens are NEVER stored in Room.
 */
@Entity(tableName = "mailboxes")
data class MailboxEntity(
  @PrimaryKey val id: String,
  val address: String,
  val createdAtMillis: Long,
  val expiresAtMillis: Long,
  val isMock: Boolean,
  val providerType: String,
  val remoteAccountId: String?,
  val isSelected: Boolean,
  val displayOrder: Long,
) {
  fun toDomain(): Mailbox {
    val resolvedProvider =
      runCatching { ProviderType.valueOf(providerType) }
        .getOrElse { if (isMock) ProviderType.MOCK else ProviderType.MAIL_TM }
    return Mailbox(
      id = id,
      address = address,
      createdAtMillis = createdAtMillis,
      expiresAtMillis = expiresAtMillis,
      isMock = isMock,
      providerType = resolvedProvider,
    )
  }

  override fun toString(): String {
    return "MailboxEntity(id=$id, address=$address, createdAtMillis=$createdAtMillis, expiresAtMillis=$expiresAtMillis, providerType=$providerType, isSelected=$isSelected)"
  }
}

fun Mailbox.toEntity(
  remoteAccountId: String?,
  isSelected: Boolean,
  displayOrder: Long,
): MailboxEntity {
  return MailboxEntity(
    id = id,
    address = address,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis,
    isMock = isMock,
    providerType = providerType.name,
    remoteAccountId = remoteAccountId,
    isSelected = isSelected,
    displayOrder = displayOrder,
  )
}
