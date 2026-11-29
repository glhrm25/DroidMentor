package com.example.droidmentor.data.model.chat

import com.example.droidmentor.data.services.chat.Content
import com.example.droidmentor.data.services.chat.Part

data class MessageContent(
    val text: String,
    val sender: Role,
)