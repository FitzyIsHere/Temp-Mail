package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.repository.MockEmailScenario

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InjectMockEmailSheet(
  onDismiss: () -> Unit,
  onInjectScenario: (MockEmailScenario) -> Unit,
  onInjectCustom: (senderName: String, senderAddress: String, subject: String, body: String) -> Unit,
) {
  var customSubject by remember { mutableStateOf("") }
  var customBody by remember { mutableStateOf("") }

  val scenarios =
    listOf(
      MockEmailScenario.OTP_LOGIN to Icons.Outlined.Password,
      MockEmailScenario.VERIFICATION_LINK to Icons.Outlined.Link,
      MockEmailScenario.SECURITY_ALERT_COMBINED to Icons.Outlined.Security,
      MockEmailScenario.HTML_RICH_WELCOME to Icons.Outlined.Code,
    )

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.inject_sheet_title),
          style = MaterialTheme.typography.titleLarge,
        )
        MockBadgePill()
      }
      Text(
        text = stringResource(R.string.inject_sheet_subtitle),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      scenarios.forEach { (scenario, icon) ->
        Surface(
          modifier =
            Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .clickable {
                onInjectScenario(scenario)
                onDismiss()
              }
              .testTag("inject_scenario_${scenario.name.lowercase()}"),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceVariant,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = scenario.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = scenario.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      HorizontalDivider(
        modifier = Modifier.padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
      )

      Text(
        text = "Custom Mock Payload",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      OutlinedTextField(
        value = customSubject,
        onValueChange = { customSubject = it },
        label = { Text("Subject") },
        placeholder = { Text("e.g. Confirm your login") },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("custom_mock_subject_input"),
      )
      OutlinedTextField(
        value = customBody,
        onValueChange = { customBody = it },
        label = { Text("Body (OTP or HTTPS verification URL)") },
        placeholder = { Text("e.g. Your OTP is 749201 or https://example.com/verify?t=abc") },
        minLines = 3,
        maxLines = 4,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("custom_mock_body_input"),
      )
      Spacer(modifier = Modifier.height(4.dp))
      MidnightPrimaryButton(
        onClick = {
          onInjectCustom(
            "Custom Test Sender",
            "tester@mock.example.invalid",
            customSubject.ifBlank { "Custom Verification Test" },
            customBody,
          )
          onDismiss()
        },
        enabled = customBody.isNotBlank(),
        modifier = Modifier.fillMaxWidth().testTag("inject_custom_mock_button"),
      ) {
        Text("Inject Custom Mock Email")
      }
    }
  }
}
