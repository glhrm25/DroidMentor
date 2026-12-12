package com.example.droidmentor.ui.title

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.droidmentor.data.repository.ConversationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * States of the app's startup flow, decided by the Title screen.
 */
sealed class StartupState {
    /** The app is checking whether a previous session was left open. */
    data object Checking : StartupState()

    /** No session to resume: the Title (main menu) is displayed. */
    data object ShowTitle : StartupState()

    /**
     * A conversation was left open when the app was terminated and must be resumed.
     *
     * @property conversationId The conversation to reopen in the Active Chat screen.
     */
    data class ResumeConversation(val conversationId: Long) : StartupState()
}

/**
 * ViewModel for the Title screen. Implements the automatic redirection on app launch:
 * if the user did not explicitly close the last conversation before the app was terminated,
 * that conversation is reopened instead of showing the main menu.
 *
 * @property repository Repository giving access to the persisted active-session flag.
 */
class TitleViewModel(
    private val repository: ConversationRepository
) : ViewModel() {

    private val _startupState = MutableStateFlow<StartupState>(StartupState.Checking)

    /**
     * The current startup state observed by the UI.
     */
    val startupState: StateFlow<StartupState> = _startupState.asStateFlow()

    /**
     * Decides what to show when the Title screen is created. Only acts once per ViewModel.
     *
     * @param isColdStart `true` when the activity is created from scratch (app launch);
     * `false` when it is being recreated (e.g. configuration change or restored task), in which
     * case the Title is shown directly because the back stack is restored by the system.
     */
    fun resolveStartup(isColdStart: Boolean) {
        if (_startupState.value != StartupState.Checking) return
        if (!isColdStart) {
            _startupState.value = StartupState.ShowTitle
            return
        }
        viewModelScope.launch {
            val active = try {
                repository.getActiveConversation()
            } catch (e: Exception) {
                if (e is CancellationException)
                    throw e
                null
            }
            _startupState.value =
                if (active != null) StartupState.ResumeConversation(active.id)
                else StartupState.ShowTitle
        }
    }

    /**
     * Must be called once the UI has navigated to the resumed conversation (i.e. the Title is
     * no longer visible), so that the Title is shown when the user comes back.
     * Has no effect if no redirection is in progress (e.g. the startup check has not finished).
     */
    fun onRedirectHandled() {
        if (_startupState.value is StartupState.ResumeConversation) {
            _startupState.value = StartupState.ShowTitle
        }
    }

    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] for instantiating [TitleViewModel].
         *
         * @param conversationRepository Repository used to find the conversation to resume.
         */
        fun factory(
            conversationRepository: ConversationRepository
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { TitleViewModel(conversationRepository) }
            }
    }
}
