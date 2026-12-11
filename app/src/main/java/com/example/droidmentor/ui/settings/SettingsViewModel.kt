package com.example.droidmentor.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.droidmentor.preferences.PreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.util.concurrent.Flow

/**
 * Represents the lifecycle state of the API Key reading process from the disk (DataStore).
 * Using a sealed class ensures that the UI can gracefully handle asynchronous state loading
 * without flickering or presenting invalid data to the user.
 */
sealed class StateApi{
    open val apiKey = ""
    
    /** Default resting state before loading starts. */
    data object IdleApiKey: StateApi()
    
    /** Actively reading the API Key from persistent storage. */
    class LoadingApiKey(override val apiKey: String): StateApi()
    
    /** The actual API Key has been loaded into memory. */
    class ValueApiKey(override val apiKey: String): StateApi()
}

/**
 * ViewModel responsible for managing the state and business logic of the Settings screen.
 * It interacts with the [PreferencesRepository] to fetch and persist the user's API Key.
 *
 * @property repository The dependency-injected repository used for persistent key storage.
 */
class SettingsViewModel(
    private val repository: PreferencesRepository
) : ViewModel() {

    private val _apiKey = MutableStateFlow<StateApi>(StateApi.IdleApiKey )
    val apiKey: StateFlow<StateApi> = _apiKey.asStateFlow()

    init {
        viewModelScope.launch {
            _apiKey.value = StateApi.LoadingApiKey(_apiKey.value.apiKey)
            val key = repository.apiKey.first()
            _apiKey.value = if ( key != null ) StateApi.ValueApiKey(key) else StateApi.IdleApiKey
        }
    }


    fun updateApiKey(newKey: String) {
        _apiKey.value = StateApi.ValueApiKey(newKey)
    }

    fun saveApiKey() {
        viewModelScope.launch {
            repository.saveApiKey(_apiKey.value.apiKey)
        }
    }

    @Suppress("UNCHECKED_CAST")
    /** Ensina a framework como instanciar parametros no viewmodel*/
    class Factory(private val repository: PreferencesRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                return SettingsViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
