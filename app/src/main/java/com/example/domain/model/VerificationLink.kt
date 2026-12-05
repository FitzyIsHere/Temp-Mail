package com.example.domain.model

data class VerificationLink(
  val url: String,
  val host: String,
  val label: String,
  val isSafeToOpen: Boolean,
  val rejectionReason: String? = null,
)
