package com.example.droidmentor.data.model.chat

/**
 * Domain value object representing the content and author of a message before it is persisted
 * and assigned a database identifier.
 *
 * @property text The body text of the message.
 * @property sender The author ([Role]) who created the message.
 */
data class MessageContent(
    val text: String,
    val sender: Role,
)