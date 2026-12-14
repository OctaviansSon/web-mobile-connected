package com.example.taskboard

import android.Manifest
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.taskboard.reminders.DeadlineNotifier
import com.example.taskboard.ui.TaskBoardApp
import com.example.taskboard.ui.theme.TaskBoardTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* the reminder checks this before posting */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only signed-in users get reminders, so ask only for them, and only once the permission is still missing
        val app = application as PlannerApp
        if (app.session.token != null && !DeadlineNotifier.hasPermission(this)) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            TaskBoardTheme {
                TaskBoardApp(application as PlannerApp)
            }
        }
    }
}
