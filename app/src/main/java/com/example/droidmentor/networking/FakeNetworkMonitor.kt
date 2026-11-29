package com.example.droidmentor.networking

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The network is always on. */
class FakeNetworkMonitor : NetworkInfo {
    override val isOnline: Flow<StatusInternet> = flowOf(StatusInternet.StatusOn)
}