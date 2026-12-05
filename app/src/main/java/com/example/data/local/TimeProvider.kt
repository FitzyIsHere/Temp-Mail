package com.example.data.local

interface TimeProvider {
  fun nowMillis(): Long
}

class SystemTimeProvider : TimeProvider {
  override fun nowMillis(): Long = System.currentTimeMillis()
}
