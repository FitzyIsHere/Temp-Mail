package com.example.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.EmailMessage
import com.example.domain.model.ProviderType
import com.example.domain.model.VerificationLink
import org.json.JSONArray
import org.json.JSONObject

@Entity(
  tableName = "email_messages",
  foreignKeys = [
    ForeignKey(
      entity = MailboxEntity::class,
      parentColumns = ["id"],
      childColumns = ["mailboxId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [
    Index(value = ["mailboxId"]),
    Index(value = ["mailboxId", "remoteId"], unique = true),
  ],
)
data class EmailMessageEntity(
  @PrimaryKey val id: String,
  val mailboxId: String,
  val senderName: String,
  val senderAddress: String,
  val subject: String,
  val plainTextBody: String,
  val sanitizedHtmlBody: String,
  val receivedAtMillis: Long,
  val isRead: Boolean,
  val extractedOtp: String?,
  val verificationLinksJson: String,
  val isMockData: Boolean,
  val providerType: String = if (isMockData) ProviderType.MOCK.name else ProviderType.MAIL_TM.name,
  val remoteId: String?,
  val intro: String,
  val hasLoadedFullBody: Boolean,
) {
  fun toDomain(): EmailMessage {
    val resolvedProvider =
      runCatching { ProviderType.valueOf(providerType) }
        .getOrElse { if (isMockData) ProviderType.MOCK else ProviderType.MAIL_TM }
    return EmailMessage(
      id = id,
      mailboxId = mailboxId,
      senderName = senderName,
      senderAddress = senderAddress,
      subject = subject,
      plainTextBody = plainTextBody,
      sanitizedHtmlBody = sanitizedHtmlBody,
      receivedAtMillis = receivedAtMillis,
      isRead = isRead,
      extractedOtp = extractedOtp,
      verificationLinks = VerificationLinkJsonCodec.decode(verificationLinksJson),
      isMockData = isMockData || resolvedProvider == ProviderType.MOCK,
      providerType = resolvedProvider,
      remoteId = remoteId,
      intro = intro,
      hasLoadedFullBody = hasLoadedFullBody,
    )
  }
}

fun EmailMessage.toEntity(): EmailMessageEntity {
  return EmailMessageEntity(
    id = id,
    mailboxId = mailboxId,
    senderName = senderName,
    senderAddress = senderAddress,
    subject = subject,
    plainTextBody = plainTextBody,
    sanitizedHtmlBody = sanitizedHtmlBody,
    receivedAtMillis = receivedAtMillis,
    isRead = isRead,
    extractedOtp = extractedOtp,
    verificationLinksJson = VerificationLinkJsonCodec.encode(verificationLinks),
    isMockData = isMockData,
    providerType = providerType.name,
    remoteId = remoteId,
    intro = intro,
    hasLoadedFullBody = hasLoadedFullBody,
  )
}

object VerificationLinkJsonCodec {
  fun encode(links: List<VerificationLink>): String {
    if (links.isEmpty()) return "[]"
    val array = JSONArray()
    links.forEach { link ->
      val obj =
        JSONObject()
          .put("url", link.url)
          .put("host", link.host)
          .put("label", link.label)
          .put("isSafeToOpen", link.isSafeToOpen)
      if (link.rejectionReason != null) {
        obj.put("rejectionReason", link.rejectionReason)
      }
      array.put(obj)
    }
    return array.toString()
  }

  fun decode(rawJson: String): List<VerificationLink> {
    if (rawJson.isBlank() || rawJson == "[]") return emptyList()
    return try {
      val array = JSONArray(rawJson)
      buildList(array.length()) {
        for (i in 0 until array.length()) {
          val obj = array.optJSONObject(i) ?: continue
          add(
            VerificationLink(
              url = obj.optString("url"),
              host = obj.optString("host"),
              label = obj.optString("label"),
              isSafeToOpen = obj.optBoolean("isSafeToOpen", false),
              rejectionReason = obj.optString("rejectionReason").takeIf { it.isNotBlank() },
            ),
          )
        }
      }
    } catch (_: Exception) {
      emptyList()
    }
  }
}
