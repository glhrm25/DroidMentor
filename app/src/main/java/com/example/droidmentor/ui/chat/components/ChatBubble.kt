package com.example.droidmentor.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.R
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.ui.chat.MessageAction
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.markdownAnimations

/**
 * Visual component that renders a single chat message bubble along with its contextual actions.
 *
 * Adapts horizontal alignment, background and text colors, and corner radius depending on whether
 * the message was sent by [Role.USER] or [Role.MODEL]. Smoothly animates container size changes
 * as content grows, applies a typewriter text reveal when [isReceiving] is active, and displays
 * any provided [actions] underneath the bubble.
 *
 * @param message The [ChatMessage] containing the text content and sender role to display.
 * @param actions Optional list of contextual [MessageAction] items rendered below the bubble
 * (e.g., an edit button for user messages). Defaults to an empty list.
 * @param isReceiving Whether this message is currently being streamed from the model, enabling
 * incremental typewriter text animation. Defaults to `false`.
 */
@Composable
fun ChatBubble(
    message: ChatMessage,
    actions: List<MessageAction> = emptyList(),
    actionsVisible: Boolean = false,
    isReceiving: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val backgroundColor: Color
    val textColor: Color
    val alignment: Arrangement.Horizontal
    val shape: RoundedCornerShape

    if (message.sender == Role.USER) {
        backgroundColor = MaterialTheme.colorScheme.primary
        textColor = MaterialTheme.colorScheme.onPrimary
        alignment = Arrangement.End
        shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)
    } else {
        backgroundColor = MaterialTheme.colorScheme.surfaceVariant
        textColor = MaterialTheme.colorScheme.onSurfaceVariant
        alignment = Arrangement.Start
        shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp)
    }

    val columnAlignment = if (message.sender == Role.USER) Alignment.End else Alignment.Start

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = alignment
    ) {
        Column(horizontalAlignment = columnAlignment) {
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    .clip(shape)
                    .then(
                        if (onClick != null) Modifier.clickable(
                            onClickLabel = stringResource(R.string.message_show_actions),
                            onClick = onClick
                        ) else Modifier
                    )
                    .background(color = backgroundColor, shape = shape)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                if (message.sender == Role.USER) {
                    Text(
                        text = message.text,
                        color = textColor,
                        style = MaterialTheme.typography.bodyLarge
                    )
                } else {
                    // Only shows message in Markdown format when it was totally received
                    // Markdown library is not compatible with the "show message chunks while receiving" thing
                    if (isReceiving) {
                        val shownText = rememberTypewriterText(message.text, enabled = true)
                        Text(
                            text = shownText,
                            color = textColor,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    } else {
                        Markdown(
                            content = message.text,
                            colors = markdownColor(text = textColor),
                            typography = markdownTypography(
                                text = MaterialTheme.typography.bodyLarge
                            )
                        )
                    }
                }
            }

            AnimatedVisibility(visible = actionsVisible) {
                MessageActionsRow(actions = actions)
            }
        }
    }
}


@Preview(showBackground = true, name = "Chat Bubbles")
@Composable
private fun ChatBubblePreview() {
    MaterialTheme {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatBubble(
                    message = ChatMessage(text = "Hi Mentor! What is a sealed class?", sender = Role.USER, 1)
                )
                ChatBubble(
                    message = ChatMessage(
                        text = "It's a class that restrains who can inherit from it.",
                        sender = Role.MODEL,
                        2
                    )
                )
            }
        }
    }
}