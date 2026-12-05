package com.example.ui.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object TimeFormatter {

  private val timeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

  private val fullDateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm:ss").withZone(ZoneId.systemDefault())

  private val shortDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault())

  fun formatCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis.coerceAtLeast(0L) + 999L) / 1000L
    val clamped = if (remainingMillis <= 0L) 0L else totalSeconds
    val minutes = clamped / 60L
    val seconds = clamped % 60L
    return "%02d:%02d".format(minutes, seconds)
  }

  fun formatRelativeOrClock(timestampMillis: Long, nowMillis: Long): String {
    val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
    return when {
      diff < 60_000L -> "Just now"
      diff < 3_600_000L -> "${diff / 60_000L}m ago"
      diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
      else -> shortDateFormatter.format(Instant.ofEpochMilli(timestampMillis))
    }
  }

  fun formatDetailTimestamp(timestampMillis: Long): String {
    return fullDateTimeFormatter.format(Instant.ofEpochMilli(timestampMillis))
  }
}
