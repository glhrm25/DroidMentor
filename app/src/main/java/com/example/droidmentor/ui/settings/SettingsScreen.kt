package com.example.droidmentor.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import com.example.droidmentor.R
import com.example.droidmentor.ui.chat.components.TopBarBanner

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val apiState by viewModel.apiKey.collectAsState()
    
    SettingsScreenContent(
        apiState = apiState,
        modifier = modifier,
        onSaveClick = { apiKey ->
            viewModel.updateApiKey(apiKey)
            viewModel.saveApiKey()
            onNavigateBack()
        },
        onNavigateBack = onNavigateBack
    )
}
@Composable
fun SettingsScreenContent(
    apiState: StateApi,
    modifier: Modifier = Modifier,
    onSaveClick: (String) -> Unit,
    onNavigateBack: ()-> Unit,

){
    var text by rememberSaveable(apiState) {
        mutableStateOf((apiState as? StateApi.ValueApiKey)?.apiKey ?: "")
    }
    val cond = apiState !is StateApi.LoadingApiKey


    Scaffold(
        topBar = { TopBarBanner(stringResource(R.string.menu_settings) ,onNavigateBack ) },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Google Gemini API Key",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("API Key") },
                enabled =   cond,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { onSaveClick(text) },
                enabled = cond && text.length > 30,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Key")
            }
        }
    }
}

@Preview(showBackground = true, name = "Settings Screen (Idle)")
@Composable
fun SettingsScreenPreview() {
    MaterialTheme {
        SettingsScreenContent(
            apiState = StateApi.IdleApiKey,
            onSaveClick = {},
            onNavigateBack = {}
        )
    }
}
