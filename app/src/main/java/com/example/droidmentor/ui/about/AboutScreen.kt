package com.example.droidmentor.ui.about

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.droidmentor.R
import com.example.droidmentor.ui.chat.components.TopBarBanner

/**
 * Stateless composable that displays static application information.
 *
 * @param onNavigateBack Callback invoked when the user taps the back navigation button.
 * @param modifier Modifier for layout adjustments on the root Scaffold.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = { TopBarBanner(stringResource(R.string.menu_about) ,onNavigateBack ) },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "DroidMentor",
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "LLM BYOK client focused on Android mentoring.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(32.dp))
            Text(
                text = "Developers:",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "• Simão Almeida (52537)")
            Text(text = "• Victor Gorincioi (52545)")
            Text(text = "• Guilherme Santos (52673)")
        }
    }
}

@Preview(showBackground = true, name = "About Screen Preview")
@Composable
fun AboutScreenPreview() {
    MaterialTheme {
        AboutScreen(
            onNavigateBack = {}
        )
    }
}
