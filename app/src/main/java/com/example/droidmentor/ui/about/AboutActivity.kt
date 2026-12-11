package com.example.droidmentor.ui.about

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.droidmentor.ui.theme.DroidMentorTheme
/** 
 * Activity hosting the About screen.
 * 
 * Since this screen only displays static information (application details and authors),
 * it does not require a ViewModel for state management. 
 * The finish() method is used to gracefully close this Activity and return to the previous screen. 
 */
class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DroidMentorTheme {
                AboutScreen(
                    onNavigateBack = { finish() }
                )
            }
        }
    }
}
