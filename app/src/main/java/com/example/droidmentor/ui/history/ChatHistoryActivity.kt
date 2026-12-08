package com.example.droidmentor.ui.history

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.droidmentor.ui.chat.ActiveChatActivity
import com.example.droidmentor.preferences.DependenciesContainer
import com.example.droidmentor.ui.theme.DroidMentorTheme

/**
 * Activity hosting the Chat History screen.
 * Displays previous chat conversations stored in the Room database,
 * provides empty state handling, and enables session removal and creation.
 */
class ChatHistoryActivity : ComponentActivity() {

    companion object {
        /**
         * Intent extra holding the ID of the conversation that the Active Chat screen must display.
         */
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"

        /**
         * Convenience helper to launch [ChatHistoryActivity] from another Activity.
         */
        fun navigateFrom(origin: ComponentActivity) {
            val intent = Intent(origin, ChatHistoryActivity::class.java)
            origin.startActivity(intent)
        }

        /**
         * Builds the intent that opens the Active Chat screen for an existing conversation.
         */
        fun activeChatIntent(origin: ComponentActivity, conversationId: Long): Intent =
            Intent(origin, ActiveChatActivity::class.java)
                .putExtra(EXTRA_CONVERSATION_ID, conversationId)

        /**
         * Resumes a conversation that was left open when the app was terminated.
         * Builds the back stack Title -> Chat History -> Active Chat, so that pressing back
         * from the resumed conversation follows the regular navigation flow.
         */
        fun resumeConversationFrom(origin: ComponentActivity, conversationId: Long) {
            origin.startActivities(
                arrayOf(
                    Intent(origin, ChatHistoryActivity::class.java),
                    activeChatIntent(origin, conversationId)
                )
            )
        }
    }

    /**
     * The dependencies to be used, obtained from the application (service locator).
     */
    private val dependencies: DependenciesContainer by lazy {
        application as DependenciesContainer
    }

    private val viewModel: ChatHistoryViewModel by viewModels {
        ChatHistoryViewModel.factory(dependencies.conversationRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DroidMentorTheme {
                ChatHistoryScreen(
                    viewModel = viewModel,
                    onNavigateBack = { finish() },
                    onSelectConversation = { conversationId ->
                        viewModel.openConversation(conversationId) { id ->
                            startActivity(activeChatIntent(this@ChatHistoryActivity, id))
                        }
                    },
                    onNewConversation = {
                        ActiveChatActivity.navigateFrom(this@ChatHistoryActivity)
                    }
                )
            }
        }
    }


}
