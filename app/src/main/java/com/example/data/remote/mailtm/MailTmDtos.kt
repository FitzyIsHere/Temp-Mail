package com.example.data.remote.mailtm

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class MailTmDomainDto(
  val id: String,
  val domain: String,
  val isActive: Boolean = true,
  val isPrivate: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class MailTmDomainCollectionDto(
  @Json(name = "hydra:member") val members: List<MailTmDomainDto> = emptyList(),
  @Json(name = "hydra:totalItems") val totalItems: Int = 0,
)

@JsonClass(generateAdapter = true)
data class MailTmAccountRequest(
  val address: String,
  val password: String,
) {
  override fun toString(): String = "MailTmAccountRequest(address=$address, password=[REDACTED])"
}

@JsonClass(generateAdapter = true)
data class MailTmAccountDto(
  val id: String,
  val address: String,
  val quota: Long = 0L,
  val used: Long = 0L,
  val isDisabled: Boolean = false,
  val isDeleted: Boolean = false,
  val createdAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class MailTmTokenRequest(
  val address: String,
  val password: String,
) {
  override fun toString(): String = "MailTmTokenRequest(address=$address, password=[REDACTED])"
}

@JsonClass(generateAdapter = true)
data class MailTmTokenResponse(
  val id: String? = null,
  val token: String,
) {
  override fun toString(): String = "MailTmTokenResponse(id=$id, token=[REDACTED])"
}

@JsonClass(generateAdapter = true)
data class MailTmAddressDto(
  val address: String = "",
  val name: String = "",
)

@JsonClass(generateAdapter = true)
data class MailTmMessageSummaryDto(
  val id: String,
  val accountId: String = "",
  val from: MailTmAddressDto? = null,
  val to: List<MailTmAddressDto> = emptyList(),
  val subject: String = "",
  val intro: String? = null,
  val seen: Boolean = false,
  val isDeleted: Boolean = false,
  val hasAttachments: Boolean = false,
  val createdAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class MailTmMessageCollectionDto(
  @Json(name = "hydra:member") val members: List<MailTmMessageSummaryDto> = emptyList(),
  @Json(name = "hydra:totalItems") val totalItems: Int = 0,
)

@JsonClass(generateAdapter = true)
data class MailTmMessageDetailDto(
  val id: String,
  val accountId: String = "",
  val from: MailTmAddressDto? = null,
  val to: List<MailTmAddressDto> = emptyList(),
  val subject: String = "",
  val intro: String? = null,
  val seen: Boolean = false,
  val isDeleted: Boolean = false,
  val hasAttachments: Boolean = false,
  val text: String? = null,
  val html: List<String>? = null,
  val createdAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class MailTmMarkSeenRequest(
  val seen: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class MailTmErrorDto(
  @Json(name = "hydra:description") val hydraDescription: String? = null,
  val detail: String? = null,
  val message: String? = null,
)
