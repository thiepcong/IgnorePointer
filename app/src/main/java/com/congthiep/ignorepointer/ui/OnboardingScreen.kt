package com.congthiep.ignorepointer.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.congthiep.ignorepointer.R

@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    val steps = listOf(
        R.string.onb_step1,
        R.string.onb_step2,
        R.string.onb_step3,
        R.string.onb_step4,
        R.string.onb_step5,
        R.string.onb_step6,
    )
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.onb_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.onb_body))
            steps.forEach { Text(stringResource(it)) }
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(stringResource(R.string.onb_open_accessibility))
            }
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    )
                },
            ) { Text(stringResource(R.string.onb_open_app_info)) }
            Text(stringResource(R.string.onb_tip), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.onb_limits), style = MaterialTheme.typography.bodySmall)
        }
    }
}
