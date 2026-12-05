package com.example.data.remote.mailtm

import com.example.data.local.TimeProvider
import com.example.data.provider.CreatedMailboxResult
import com.example.data.provider.EmailServiceProvider
import com.example.data.provider.ProviderMessageDetail
import com.example.data.provider.ProviderMessageSummary
import com.example.domain.model.ProviderException
import com.example.domain.model.ProviderType
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException
import org.jsoup.Jsoup
import retrofit2.Response

class MailTmEmailProvider(
  private val api: MailTmApiService,
  private val moshi: Moshi = MailTmApiFactory.createMoshi(),
  private val timeProvider: TimeProvider,
  private val random: SecureRandom = SecureRandom(),
) : EmailServiceProvider {

  override val providerType: ProviderType = ProviderType.MAIL_TM

  private val localPrefixes =
    listOf(
      "amber",
      "atlas",
      "breeze",
      "cedar",
      "cipher",
      "cobalt",
      "delta",
      "echo",
      "ember",
      "frost",
      "harbor",
      "iris",
      "lumen",
      "maple",
      "nova",
      "orbit",
      "pulse",
      "quartz",
      "river",
      "zephyr",
    )

  private val alphaNum = "abcdefghijklmnopqrstuvwxyz0123456789"
  private val passwordChars =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#\$%^&*"

  override suspend fun createMailbox(existingAddresses: Set<String>): CreatedMailboxResult {
    val domainsResponse = safeApiCall { api.getDomains() }
    val domain = selectValidDomain(domainsResponse)

    var lastValidationError: ProviderException.ValidationException? = null
    repeat(3) {
      val address = generateUniqueAddress(domain, existingAddresses)
      val password = generateStrongPassword()

      val accountResponse =
        try {
          api.createAccount(MailTmAccountRequest(address = address, password = password))
        } catch (c: CancellationException) {
          throw c
        } catch (_: IOException) {
          throw ProviderException.OfflineException()
        } catch (_: Exception) {
          throw ProviderException.ProviderUnavailableException()
        }

      if (accountResponse.isSuccessful) {
        val account =
          accountResponse.body()
            ?: throw ProviderException.ProviderUnavailableException(
              message = "Provider returned empty account payload.",
            )
        val token = authenticate(address = account.address, password = password)
        return CreatedMailboxResult(
          address = account.address,
          remoteAccountId = account.id,
          password = password,
          accessToken = token,
          isMock = false,
        )
      } else if (accountResponse.code() == 422) {
        lastValidationError = mapHttpError(accountResponse) as? ProviderException.ValidationException
          ?: ProviderException.ValidationException("Address validation failed")
      } else {
        throw mapHttpError(accountResponse)
      }
    }

    throw lastValidationError
      ?: ProviderException.ProviderUnavailableException(message = "Could not create mailbox.")
  }

  override suspend fun authenticate(address: String, password: String): String {
    val tokenResponse =
      safeApiCall { api.createToken(MailTmTokenRequest(address = address, password = password)) }
    if (tokenResponse.token.isBlank()) {
      throw ProviderException.AuthenticationExpiredException("Provider returned empty token.")
    }
    return tokenResponse.token
  }

  override suspend fun fetchMessages(accessToken: String): List<ProviderMessageSummary> {
    val collection = safeApiCall { api.getMessages(bearerHeader(accessToken)) }
    return collection.members
      .filter { !it.isDeleted }
      .map { dto ->
        ProviderMessageSummary(
          remoteId = dto.id,
          senderName = dto.from?.name?.ifBlank { dto.from.address } ?: dto.from?.address.orEmpty(),
          senderAddress = dto.from?.address.orEmpty(),
          subject = dto.subject.ifBlank { "(No Subject)" },
          intro = dto.intro.orEmpty(),
          receivedAtMillis = parseIsoTimestamp(dto.createdAt),
          isRead = dto.seen,
          isMockData = false,
        )
      }
  }

  override suspend fun fetchMessageDetail(
    accessToken: String,
    messageId: String,
  ): ProviderMessageDetail {
    val dto = safeApiCall { api.getMessageDetail(bearerHeader(accessToken), messageId) }
    val joinedHtml = dto.html?.joinToString(separator = "\n")?.trim().orEmpty()
    val plainBody =
      dto.text?.takeIf { it.isNotBlank() }
        ?: joinedHtml.takeIf { it.isNotBlank() }?.let { Jsoup.parse(it).text() }
        ?: dto.intro.orEmpty()

    return ProviderMessageDetail(
      remoteId = dto.id,
      senderName = dto.from?.name?.ifBlank { dto.from.address } ?: dto.from?.address.orEmpty(),
      senderAddress = dto.from?.address.orEmpty(),
      subject = dto.subject.ifBlank { "(No Subject)" },
      plainTextBody = plainBody,
      rawHtmlBody = joinedHtml,
      receivedAtMillis = parseIsoTimestamp(dto.createdAt),
      isRead = dto.seen,
      isMockData = false,
    )
  }

  override suspend fun markMessageAsRead(accessToken: String, messageId: String) {
    val response =
      try {
        api.markMessageAsSeen(
          bearerToken = bearerHeader(accessToken),
          messageId = messageId,
          body = MailTmMarkSeenRequest(seen = true),
        )
      } catch (c: CancellationException) {
        throw c
      } catch (_: IOException) {
        throw ProviderException.OfflineException()
      } catch (_: Exception) {
        throw ProviderException.ProviderUnavailableException()
      }
    if (!response.isSuccessful) {
      throw mapHttpError(response)
    }
  }

  override suspend fun deleteMessage(accessToken: String, messageId: String) {
    val response =
      try {
        api.deleteMessage(bearerToken = bearerHeader(accessToken), messageId = messageId)
      } catch (c: CancellationException) {
        throw c
      } catch (_: IOException) {
        throw ProviderException.OfflineException()
      } catch (_: Exception) {
        throw ProviderException.ProviderUnavailableException()
      }
    if (!response.isSuccessful && response.code() != 404) {
      throw mapHttpError(response)
    }
  }

  override suspend fun deleteMailbox(accessToken: String, remoteAccountId: String) {
    if (remoteAccountId.isBlank() || accessToken.isBlank()) return
    val response =
      try {
        api.deleteAccount(bearerToken = bearerHeader(accessToken), accountId = remoteAccountId)
      } catch (c: CancellationException) {
        throw c
      } catch (_: IOException) {
        throw ProviderException.OfflineException()
      } catch (_: Exception) {
        throw ProviderException.ProviderUnavailableException()
      }
    if (!response.isSuccessful && response.code() != 404) {
      throw mapHttpError(response)
    }
  }

  private fun selectValidDomain(collection: MailTmDomainCollectionDto): String {
    val activePublic =
      collection.members.firstOrNull { it.isActive && !it.isPrivate && it.domain.isNotBlank() }
    return activePublic?.domain
      ?: throw ProviderException.ProviderUnavailableException(
        message = "No active Mail.tm domains are currently available.",
      )
  }

  private fun generateUniqueAddress(domain: String, existingAddresses: Set<String>): String {
    repeat(15) {
      val prefix = localPrefixes[random.nextInt(localPrefixes.size)]
      val suffix = buildString(6) {
        repeat(6) { append(alphaNum[random.nextInt(alphaNum.length)]) }
      }
      val candidate = "$prefix.$suffix@$domain"
      if (candidate !in existingAddresses) return candidate
    }
    val fallback = buildString(10) {
      repeat(10) { append(alphaNum[random.nextInt(alphaNum.length)]) }
    }
    return "tm$fallback@$domain"
  }

  private fun generateStrongPassword(): String {
    return buildString(18) {
      repeat(18) { append(passwordChars[random.nextInt(passwordChars.length)]) }
    }
  }

  private fun bearerHeader(token: String): String = "Bearer $token"

  private suspend fun <T> safeApiCall(call: suspend () -> Response<T>): T {
    val response =
      try {
        call()
      } catch (c: CancellationException) {
        throw c
      } catch (p: ProviderException) {
        throw p
      } catch (_: JsonEncodingException) {
        throw ProviderException.ProviderUnavailableException(
          message = "Invalid or malformed response from Mail.tm.",
        )
      } catch (_: JsonDataException) {
        throw ProviderException.ProviderUnavailableException(
          message = "Unexpected response structure from Mail.tm.",
        )
      } catch (_: IOException) {
        throw ProviderException.OfflineException()
      } catch (_: Exception) {
        throw ProviderException.ProviderUnavailableException(
          message = "Unexpected response from Mail.tm.",
        )
      }

    if (response.isSuccessful) {
      return response.body()
        ?: throw ProviderException.ProviderUnavailableException(
          httpCode = response.code(),
          message = "Empty response received from Mail.tm.",
        )
    }
    throw mapHttpError(response)
  }

  private fun mapHttpError(response: Response<*>): ProviderException {
    val code = response.code()
    return when (code) {
      401 -> ProviderException.AuthenticationExpiredException()
      429 -> {
        val retryAfter = response.headers()["Retry-After"]?.trim()?.toIntOrNull()?.coerceAtLeast(1)
        ProviderException.RateLimitedException(retryAfterSeconds = retryAfter)
      }
      422,
      400 -> {
        val detail = parseSafeErrorDetail(response) ?: "Request rejected by provider (HTTP $code)."
        ProviderException.ValidationException(detail = detail)
      }
      404 -> ProviderException.ProviderUnavailableException(httpCode = 404, message = "Resource not found on provider.")
      in 500..599 -> ProviderException.ProviderUnavailableException(httpCode = code)
      else -> ProviderException.ProviderUnavailableException(httpCode = code)
    }
  }

  private fun parseSafeErrorDetail(response: Response<*>): String? {
    val raw =
      try {
        response.errorBody()?.string()
      } catch (_: Exception) {
        null
      } ?: return null
    return try {
      val adapter = moshi.adapter(MailTmErrorDto::class.java)
      val dto = adapter.fromJson(raw)
      (dto?.hydraDescription ?: dto?.detail ?: dto?.message)?.take(180)
    } catch (_: Exception) {
      null
    }
  }

  private fun parseIsoTimestamp(iso: String?): Long {
    if (iso.isNullOrBlank()) return timeProvider.nowMillis()
    return try {
      Instant.parse(iso).toEpochMilli()
    } catch (_: Exception) {
      try {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()
      } catch (_: Exception) {
        timeProvider.nowMillis()
      }
    }
  }
}
