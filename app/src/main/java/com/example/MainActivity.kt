package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import com.example.auth.attemptAutoSignIn
import com.example.data.sync.SyncWorker
import com.example.ui.AppRoot
import com.example.ui.theme.SijilAlFahdTheme
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Disable Firestore's disk persistence: app data must be fetched from the server online.
        runCatching {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id)).firestoreSettings =
                FirebaseFirestoreSettings.Builder()
                    .setPersistenceEnabled(false)
                    .build()
        }

        // Queue sync on every launch; WorkManager waits for internet automatically.
        SyncWorker.scheduleImmediateOnConnect(applicationContext)
        SyncWorker.schedulePeriodic(applicationContext)

        // Silently restore a previously authorized Google session when possible.
        // Android requires explicit consent for first-time account authorization.
        attemptAutoSignIn(
            context = this,
            credentialManager = CredentialManager.create(this),
            onAuthSuccess = {
                SyncWorker.scheduleImmediateOnConnect(applicationContext)
                SyncWorker.schedulePeriodic(applicationContext)
            },
            onUnauthenticated = {
                // Preserve all pending local records; retry on the next app launch.
            },
            scope = lifecycleScope
        )

        setContent {
            SijilAlFahdTheme {
                AppRoot()
            }
        }
    }
}
