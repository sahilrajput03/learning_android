package com.sahilrajput.pomodoro.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RunningScreen(
  viewModel: RunningRoutineViewModel,
  modifier: Modifier = Modifier
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val selectedRoutine = if (state.debugMode) {
    RunningRoutines.debugRoutine
  } else {
    RunningRoutines.all.first { it.id == state.selectedRoutineId }
  }
  val visibleCompletedRuns = completedRunsForMode(state.completedRuns, state.debugMode)
  var routineMenuExpanded by rememberSaveable { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Text("Running routine", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Debug mode", style = MaterialTheme.typography.titleSmall)
        Text(
          "Uses Test with 1-second warm-up, run/walk, and cooldown.",
          style = MaterialTheme.typography.bodySmall
        )
      }
      Switch(
        checked = state.debugMode,
        onCheckedChange = viewModel::setDebugMode,
        enabled = !state.isActive
      )
    }
    Box {
      OutlinedButton(
        onClick = { routineMenuExpanded = true },
        enabled = !state.isActive && !state.debugMode,
        modifier = Modifier.fillMaxWidth()
      ) {
        Text(selectedRoutine.displayName, textAlign = TextAlign.Center)
      }
      DropdownMenu(
        expanded = routineMenuExpanded,
        onDismissRequest = { routineMenuExpanded = false },
        modifier = Modifier.widthIn(min = 320.dp)
      ) {
        RunningRoutines.all.forEach { routine ->
          DropdownMenuItem(
            text = { Text(routine.displayName) },
            onClick = {
              viewModel.selectRoutine(routine.id)
              routineMenuExpanded = false
            }
          )
        }
      }
    }
    Text(
      if (state.logFolderUri == null) {
        "Choose a folder in Running settings to save history to running.json. Until then, logs stay in app storage."
      } else {
        "Run history is saved to running.json in ${state.logFolderName ?: "the selected folder"}."
      },
      style = MaterialTheme.typography.bodySmall
    )
    state.logStorageError?.let { error ->
      Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }

    if (state.isActive) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp)
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(state.currentStep, style = MaterialTheme.typography.titleLarge)
          if (state.currentLoop > 0) {
            Text("Rep ${state.currentLoop} of ${selectedRoutine.loops}", style = MaterialTheme.typography.bodyMedium)
          }
          if (state.remainingSeconds > 0) {
            Text(
              formatRunningTime(state.remainingSeconds),
              fontSize = 56.sp,
              fontWeight = FontWeight.Light,
              textAlign = TextAlign.Center
            )
          } else {
            Text("Audio cue", style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    } else {
      Text(
        "Choose a week preset, then start. Audio cues mark brisk walk, run, walk, cooldown, and completion.",
        style = MaterialTheme.typography.bodyMedium
      )
    }

    if (state.isActive) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        OutlinedButton(
          onClick = viewModel::previousStage,
          enabled = state.currentStageNumber > 1,
          modifier = Modifier.weight(1f)
        ) {
          Text("Previous")
        }
        Text(
          "${state.currentStageNumber} / ${state.totalStages}",
          modifier = Modifier.weight(1f),
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(
          onClick = viewModel::nextStage,
          enabled = state.currentStageNumber in 1..state.totalStages,
          modifier = Modifier.weight(1f)
        ) {
          Text(if (state.currentStageNumber == state.totalStages) "Finish" else "Next")
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Button(
        onClick = viewModel::togglePlayback,
        modifier = Modifier.weight(1f)
      ) {
        Text(
          when {
            !state.isActive -> "Start routine"
            state.isRunning -> "Pause"
            else -> "Resume"
          }
        )
      }
      if (state.isActive) {
        OutlinedButton(onClick = viewModel::stop) { Text("Stop") }
      }
    }

    Text(
      if (state.debugMode) "Completed Test runs" else "Completed runs",
      style = MaterialTheme.typography.titleMedium
    )
    if (visibleCompletedRuns.isEmpty()) {
      Text(
        if (state.debugMode) "No completed Test runs yet." else "No completed runs yet.",
        style = MaterialTheme.typography.bodyMedium
      )
    } else {
      visibleCompletedRuns.forEach { log ->
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(log.routineName, style = MaterialTheme.typography.titleSmall)
              Text(
                formatRunningLogDate(log.completedAtMillis),
                style = MaterialTheme.typography.bodySmall
              )
            }
            TextButton(onClick = { viewModel.deleteCompletedRun(log.id) }) {
              Text("Delete")
            }
          }
        }
      }
    }

    state.message?.let { message ->
      Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = if (state.currentStep == "Audio error") {
          MaterialTheme.colorScheme.error
        } else {
          MaterialTheme.colorScheme.primary
        }
      )
    }
  }
}

@Composable
fun RunningRoutineSettingsScreen(
  viewModel: RunningRoutineViewModel,
  onChooseFolder: () -> Unit,
  modifier: Modifier = Modifier
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Text("Running log storage", style = MaterialTheme.typography.titleLarge)
    Text(
      "Completed running sessions are saved in running.json. Choose a folder where the app can create and update this file.",
      style = MaterialTheme.typography.bodyMedium
    )
    Text(
      if (state.logFolderUri == null) {
        "No folder selected. Existing app-stored logs will be copied when you choose one."
      } else {
        "Current folder: ${state.logFolderName ?: "Selected folder"}/running.json"
      },
      style = MaterialTheme.typography.bodyMedium
    )
    Button(onClick = onChooseFolder) {
      Text(if (state.logFolderUri == null) "Choose folder" else "Change folder")
    }
    state.logStorageError?.let { error ->
      Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
  }
}

private fun formatRunningTime(seconds: Int): String =
  "%02d:%02d".format(seconds / 60, seconds % 60)

private fun formatRunningLogDate(timestamp: Long): String =
  SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()).format(Date(timestamp))
