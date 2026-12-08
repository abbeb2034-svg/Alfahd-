package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.AppRoot
import com.example.data.sync.SyncWorker
import com.example.ui.theme.SijilAlFahdTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Queue a network-constrained sync immediately. WorkManager keeps it pending
        // while offline and starts it automatically as soon as connectivity returns.
        SyncWorker.scheduleImmediateOnConnect(applicationContext)
        // Safety net for later connectivity changes while the app is not in the foreground.
        SyncWorker.schedulePeriodic(applicationContext)
        setContent {
            SijilAlFahdTheme {
                AppRoot()
            }
        }
    }
}
