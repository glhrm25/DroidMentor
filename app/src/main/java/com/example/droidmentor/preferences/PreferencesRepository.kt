package com.example.droidmentor.preferences

import kotlinx.coroutines.flow.Flow
/**
 * Contract defining the behavior for accessing and persisting application preferences.
 * 
 * Specifically, this repository manages the user's "Bring Your Own Key" (BYOK) API key 
 * which is essential for communication with the LLM API.
 * 
 * Using an interface allows the application to cleanly adhere to the Dependency Inversion Principle,
 * enabling seamless replacement of the persistent data store with in-memory implementations (Fakes)
 * during UI or Unit testing.
 */
interface PreferencesRepository {
    val apiKey: Flow<String?>
    suspend fun saveApiKey(key: String)
}