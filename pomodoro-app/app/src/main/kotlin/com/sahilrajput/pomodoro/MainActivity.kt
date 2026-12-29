package com.sahilrajput.pomodoro

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sahilrajput.pomodoro.ui.theme.PomodoroAppTheme

class MainActivity : ComponentActivity() {
  var requestedTab by mutableStateOf<Int?>(null)
    private set

  override fun onResume() {
    super.onResume()
    setVolumeControlStream(AudioManager.STREAM_MUSIC)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    requestedTab = intent.requestedTab()

    enableEdgeToEdge()
    setContent {
      PomodoroAppTheme { Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MainNavigation() } }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    requestedTab = intent.requestedTab()
  }

  fun consumeRequestedTab() {
    requestedTab = null
  }

  private fun Intent.requestedTab(): Int? =
    getIntExtra(EXTRA_OPEN_TAB, -1).takeIf { it in 0..3 }

  companion object {
    const val EXTRA_OPEN_TAB = "com.sahilrajput.pomodoro.OPEN_TAB"
    const val TAB_TIMEBLOCKS = 2
  }
}
