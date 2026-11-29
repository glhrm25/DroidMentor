package com.example.droidmentor.networking

import kotlinx.coroutines.flow.Flow

/**
 * Abstraction for observing the device's internet connectivity state.
 *
 * Decouples components such as [com.example.droidmentor.ui.chat.ActiveChatViewModel] from Android's `ConnectivityManager`,
 * allowing connectivity changes to be observed reactively and easily mocked in unit tests.
 */
interface NetworkInfo {

    /**
     * Reactive [Flow] emitting updates whenever the device's internet availability changes,
     * represented as a [StatusInternet] state.
     */
    val isOnline: Flow<StatusInternet>
}