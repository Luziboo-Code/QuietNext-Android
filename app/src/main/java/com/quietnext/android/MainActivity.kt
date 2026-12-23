package com.quietnext.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.quietnext.android.reminder.ReminderScheduler
import com.quietnext.android.ui.QuietNextRoot

class MainActivity : ComponentActivity() {
    private val openCalendarRequest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        val container = (application as QuietNextApp).container
        setContent {
            QuietNextRoot(
                container = container,
                openCalendarRequest = openCalendarRequest.value,
                onOpenCalendarHandled = { openCalendarRequest.value = false },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(ReminderScheduler.EXTRA_OPEN_CALENDAR, false) == true) {
            openCalendarRequest.value = true
        }
    }
}
