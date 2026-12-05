package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.notifications.NotificationPreferencesStore
import com.example.domain.model.EmailMessage
import com.example.domain.model.Mailbox
import com.example.domain.model.ProviderType

interface EmailNotificationDispatcher {
  fun hasNotificationPermission(): Boolean

  fun notifyIncomingEmails(
    mailbox: Mailbox,
    newUnreadMessages: List<EmailMessage>,
    isDebugBuild: Boolean,
    nowMillis: Long,
  ): Boolean
}

class AndroidEmailNotificationDispatcher(
  context: Context,
  private val preferencesStore: NotificationPreferencesStore,
) : EmailNotificationDispatcher {

  companion object {
    const val CHANNEL_ID = "tempmail_incoming"
  }

  private val appContext = context.applicationContext

  override fun hasNotificationPermission(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      appContext,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  override fun notifyIncomingEmails(
    mailbox: Mailbox,
    newUnreadMessages: List<EmailMessage>,
    isDebugBuild: Boolean,
    nowMillis: Long,
  ): Boolean {
    if (!preferencesStore.notificationsEnabled.value) return false
    if (!hasNotificationPermission()) return false
    if (mailbox.isExpired(nowMillis)) return false

    val eligible =
      newUnreadMessages.filter { msg ->
        msg.mailboxId == mailbox.id &&
          !msg.isRead &&
          (isDebugBuild || (!msg.isMockData && msg.providerType != ProviderType.MOCK)) &&
          !preferencesStore.hasNotified(dedupKey(msg))
      }

    if (eligible.isEmpty()) return false

    ensureChannel()

    val intent =
      Intent(appContext, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        appContext,
        mailbox.id.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    // Privacy-first public lockscreen notification: hides address, sender, subject, and OTP.
    val publicNotification =
      NotificationCompat.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_tempmail)
        .setContentTitle(appContext.getString(R.string.notification_public_title))
        .setContentText(appContext.getString(R.string.notification_public_body))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setAutoCancel(true)
        .build()

    // Private notification shows only message count & target mailbox address (never OTP or body).
    val privateBody =
      if (eligible.size == 1) {
        appContext.getString(R.string.notification_private_single_body, mailbox.address)
      } else {
        appContext.getString(R.string.notification_private_multi_body, eligible.size, mailbox.address)
      }

    val notification =
      NotificationCompat.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_tempmail)
        .setContentTitle(appContext.getString(R.string.notification_private_title))
        .setContentText(privateBody)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(publicNotification)
        .setContentIntent(pendingIntent)
        .setOnlyAlertOnce(true)
        .setAutoCancel(true)
        .build()

    return try {
      NotificationManagerCompat.from(appContext).notify(mailbox.id.hashCode(), notification)
      preferencesStore.markNotified(eligible.map(::dedupKey))
      true
    } catch (_: SecurityException) {
      false
    }
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager =
      appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel =
      NotificationChannel(
          CHANNEL_ID,
          appContext.getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        )
        .apply {
          description = appContext.getString(R.string.notification_channel_desc)
          lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
    manager.createNotificationChannel(channel)
  }

  private fun dedupKey(message: EmailMessage): String =
    "${message.mailboxId}:${message.remoteId ?: message.id}"
}
