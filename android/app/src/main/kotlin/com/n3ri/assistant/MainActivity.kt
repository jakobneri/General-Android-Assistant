package com.n3ri.assistant

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import com.n3ri.assistant.ui.TestScreen
import com.n3ri.assistant.wake.WakeWordService

class MainActivity : ComponentActivity() {
    /** Grows when the app comes to the front, so that the screen reads the permissions again. */
    private val resumes = mutableIntStateOf(0)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        resumes.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        EventLog.load(this)
        setContent {
            TestScreen(
                refresh = resumes.intValue,
                askMicrophone = {
                    ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
                },
                askBluetooth = { ask.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
        // Android allows the microphone only from here, so a restart of the phone needs this.
        if (Store.of(this).wakeOn && !WakeWordService.running) WakeWordService.start(this)
    }
}
