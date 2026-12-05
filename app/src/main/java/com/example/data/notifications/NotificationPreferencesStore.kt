package com.example.data.notifications

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface NotificationPreferencesStore {
  val notificationsEnabled: StateFlow<Boolean>

  fun setNotificationsEnabled(enabled: Boolean)

  fun hasNotified(messageKey: String): Boolean

  fun markNotified(messageKeys: Collection<String>)
}

class SharedPreferencesNotificationPreferencesStore(
  context: Context,
) : NotificationPreferencesStore {

  companion object {
    private const val PREFS_NAME = "tempmail_notification_prefs"
    private const val KEY_ENABLED = "incoming_alerts_enabled"
    private const val KEY_NOTIFIED_IDS = "notified_message_keys"
    private const val MAX_TRACKED_KEYS = 250
  }

  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val lock = Any()
  private val trackedKeys = LinkedHashSet<String>()

  private val _notificationsEnabled =
    MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
  override val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

  init {
    val saved = prefs.getStringSet(KEY_NOTIFIED_IDS, emptySet()).orEmpty()
    synchronized(lock) {
      trackedKeys.addAll(saved)
    }
  }

  override fun setNotificationsEnabled(enabled: Boolean) {
    _notificationsEnabled.value = enabled
    prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
  }

  override fun hasNotified(messageKey: String): Boolean {
    synchronized(lock) {
      return messageKey in trackedKeys
    }
  }

  override fun markNotified(messageKeys: Collection<String>) {
    if (messageKeys.isEmpty()) return
    val snapshot =
      synchronized(lock) {
        messageKeys.forEach { key ->
          trackedKeys.remove(key)
          trackedKeys.add(key)
        }
        while (trackedKeys.size > MAX_TRACKED_KEYS) {
          val iterator = trackedKeys.iterator()
          if (iterator.hasNext()) {
            iterator.next()
            iterator.remove()
          }
        }
        trackedKeys.toSet()
      }
    prefs.edit().putStringSet(KEY_NOTIFIED_IDS, snapshot).apply()
  }
}

class InMemoryNotificationPreferencesStore(
  initialEnabled: Boolean = false,
) : NotificationPreferencesStore {
  private val _notificationsEnabled = MutableStateFlow(initialEnabled)
  override val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

  private val keys = LinkedHashSet<String>()

  @Synchronized
  override fun setNotificationsEnabled(enabled: Boolean) {
    _notificationsEnabled.value = enabled
  }

  @Synchronized
  override fun hasNotified(messageKey: String): Boolean = messageKey in keys

  @Synchronized
  override fun markNotified(messageKeys: Collection<String>) {
    keys.addAll(messageKeys)
  }
}
