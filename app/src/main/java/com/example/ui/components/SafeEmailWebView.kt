package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.domain.model.VerificationLink
import com.example.domain.parser.HtmlSanitizer
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusActiveGreen

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SafeEmailWebView(
  sanitizedHtml: String,
  isDarkTheme: Boolean,
  onLinkClicked: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val wrappedHtml =
    remember(sanitizedHtml, isDarkTheme) {
      HtmlSanitizer.wrapForSafeWebView(sanitizedHtml, isDarkTheme)
    }

  AndroidView(
    modifier = modifier.fillMaxWidth(),
    factory = { context ->
      WebView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        settings.apply {
          javaScriptEnabled = false
          allowFileAccess = false
          allowContentAccess = false
          @Suppress("DEPRECATION")
          allowFileAccessFromFileURLs = false
          @Suppress("DEPRECATION")
          allowUniversalAccessFromFileURLs = false
          @Suppress("DEPRECATION")
          saveFormData = false
          domStorageEnabled = false
          @Suppress("DEPRECATION")
          databaseEnabled = false
          safeBrowsingEnabled = true
          mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
          setSupportZoom(false)
          builtInZoomControls = false
        }
        webViewClient =
          object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val url = request?.url?.toString().orEmpty()
              if (url.isNotBlank() && url != "#blocked") {
                onLinkClicked(url)
              }
              return true
            }

            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): android.webkit.WebResourceResponse? {
              val scheme = request?.url?.scheme?.lowercase()
              if (scheme != null && scheme != "https" && scheme != "about") {
                return android.webkit.WebResourceResponse(
                  "text/plain",
                  "utf-8",
                  java.io.ByteArrayInputStream(ByteArray(0)),
                )
              }
              return super.shouldInterceptRequest(view, request)
            }
          }
      }
    },
    update = { webView ->
      webView.loadDataWithBaseURL(null, wrappedHtml, "text/html", "UTF-8", null)
    },
  )
}

@Composable
fun UrlConfirmationDialog(
  link: VerificationLink,
  onConfirmOpen: (VerificationLink) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    shape = MaterialTheme.shapes.large,
    icon = {
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.link_confirm_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.link_confirm_warning),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = StatusActiveGreen,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "${stringResource(R.string.link_confirm_domain)}: ${link.host}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = link.url,
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 4,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmOpen(link) },
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("confirm_open_link_button"),
      ) {
        Text(stringResource(R.string.link_confirm_open))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("cancel_open_link_button"),
      ) {
        Text(stringResource(R.string.link_confirm_cancel))
      }
    },
  )
}

@Composable
fun BlockedUrlDialog(
  link: VerificationLink,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    shape = MaterialTheme.shapes.large,
    icon = {
      Icon(
        imageVector = Icons.Outlined.GppBad,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.unsafe_link_blocked),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = link.rejectionReason ?: "This URL failed security validation and cannot be opened.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = link.url,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.dismiss_action))
      }
    },
  )
}
