package com.example.droidmentor.networking

import kotlinx.coroutines.flow.Flow

interface NetworkInfo {
    val isOnline: Flow<StatusInternet>
}