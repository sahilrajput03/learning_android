package com.sahilrajput.pomodoro.ui.main

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RunningRoutineUiState(
  val selectedRoutineId: String = RunningRoutines.all.first().id,
  val isActive: Boolean = false,
  val isRunning: Boolean = false,
  val currentStep: String = "Ready",
  val currentLoop: Int = 0,
  val remainingSeconds: Int = 0,
  val message: String? = null
)

class RunningRoutineViewModel(application: Application) : AndroidViewModel(application) {
  private val _uiState = MutableStateFlow(RunningRoutineUiState())
  val uiState: StateFlow<RunningRoutineUiState> = _uiState.asStateFlow()
  private var steps: List<RunningRoutineStep> = emptyList()
  private var stepIndex = 0
  private var timerJob: Job? = null
  private var player: MediaPlayer? = null

  fun selectRoutine(routineId: String) {
    if (_uiState.value.isActive) return
    if (RunningRoutines.all.none { it.id == routineId }) {
      _uiState.update { it.copy(message = "That running routine is unavailable.") }
      return
    }
    _uiState.update {
      it.copy(
        selectedRoutineId = routineId,
        currentStep = "Ready",
        currentLoop = 0,
        remainingSeconds = 0,
        message = null
      )
    }
  }

  fun togglePlayback() {
    val state = _uiState.value
    when {
      !state.isActive -> start()
      state.isRunning -> pause()
      else -> resume()
    }
  }

  fun stop() {
    timerJob?.cancel()
    timerJob = null
    releasePlayer()
    steps = emptyList()
    stepIndex = 0
    stopKeepAlive()
    _uiState.update {
      it.copy(
        isActive = false,
        isRunning = false,
        currentStep = "Stopped",
        currentLoop = 0,
        remainingSeconds = 0,
        message = "Routine stopped."
      )
    }
  }

  private fun start() {
    val routine = RunningRoutines.all.first { it.id == _uiState.value.selectedRoutineId }
    steps = buildRunningRoutineSteps(routine)
    stepIndex = 0
    startKeepAlive()
    _uiState.update {
      it.copy(
        isActive = true,
        isRunning = true,
        currentStep = "Starting",
        currentLoop = 0,
        remainingSeconds = 0,
        message = null
      )
    }
    executeCurrentStep()
  }

  private fun pause() {
    timerJob?.cancel()
    timerJob = null
    player?.let { current ->
      if (current.isPlaying) current.pause()
    }
    stopKeepAlive()
    _uiState.update { it.copy(isRunning = false) }
  }

  private fun resume() {
    startKeepAlive()
    _uiState.update { it.copy(isRunning = true) }
    when (val step = steps.getOrNull(stepIndex)) {
      is RunningCueStep -> {
        val current = player
        if (current == null) executeCurrentStep() else current.start()
      }
      is RunningIntervalStep -> startInterval(step, _uiState.value.remainingSeconds)
      null -> finishRoutine()
    }
  }

  private fun executeCurrentStep() {
    if (!_uiState.value.isRunning) return
    when (val step = steps.getOrNull(stepIndex)) {
      is RunningCueStep -> playCue(step)
      is RunningIntervalStep -> startInterval(step, step.durationSeconds)
      null -> finishRoutine()
    }
  }

  private fun playCue(step: RunningCueStep) {
    releasePlayer()
    val current = MediaPlayer.create(getApplication(), step.audioResource)
    if (current == null) {
      failPlayback(step.label)
      return
    }
    player = current
    current.setOnCompletionListener { completed ->
      if (player === completed) {
        player = null
        completed.release()
        stepIndex++
        executeCurrentStep()
      }
    }
    current.setOnErrorListener { failed, _, _ ->
      if (player === failed) {
        player = null
        failed.release()
        failPlayback(step.label)
      }
      true
    }
    current.start()
    _uiState.update {
      it.copy(currentStep = step.label, currentLoop = step.loop, remainingSeconds = 0)
    }
  }

  private fun startInterval(step: RunningIntervalStep, seconds: Int) {
    timerJob?.cancel()
    val duration = seconds.takeIf { it > 0 } ?: step.durationSeconds
    _uiState.update {
      it.copy(
        currentStep = step.label,
        currentLoop = step.loop,
        remainingSeconds = duration
      )
    }
    timerJob = viewModelScope.launch {
      while (isActive) {
        delay(1000)
        val state = _uiState.value
        if (!state.isActive || !state.isRunning) break
        if (state.remainingSeconds <= 1) {
          _uiState.update { it.copy(remainingSeconds = 0) }
          timerJob = null
          stepIndex++
          executeCurrentStep()
          break
        }
        _uiState.update { it.copy(remainingSeconds = it.remainingSeconds - 1) }
      }
    }
  }

  private fun finishRoutine() {
    timerJob?.cancel()
    timerJob = null
    releasePlayer()
    steps = emptyList()
    stepIndex = 0
    stopKeepAlive()
    _uiState.update {
      it.copy(
        isActive = false,
        isRunning = false,
        currentStep = "Complete",
        remainingSeconds = 0,
        message = "You are free now."
      )
    }
  }

  private fun failPlayback(label: String) {
    timerJob?.cancel()
    timerJob = null
    releasePlayer()
    steps = emptyList()
    stepIndex = 0
    stopKeepAlive()
    _uiState.update {
      it.copy(
        isActive = false,
        isRunning = false,
        currentStep = "Audio error",
        remainingSeconds = 0,
        message = "Couldn't play the \"$label\" audio cue."
      )
    }
  }

  private fun releasePlayer() {
    val current = player ?: return
    player = null
    current.setOnCompletionListener(null)
    current.setOnErrorListener(null)
    try {
      if (current.isPlaying) current.stop()
    } catch (_: IllegalStateException) {
      // The player can already be in a terminal state.
    } finally {
      current.release()
    }
  }

  private fun startKeepAlive() {
    ContextCompat.startForegroundService(
      getApplication(),
      Intent(getApplication(), RunningRoutineService::class.java)
    )
  }

  private fun stopKeepAlive() {
    getApplication<Application>().stopService(
      Intent(getApplication(), RunningRoutineService::class.java)
    )
  }

  override fun onCleared() {
    timerJob?.cancel()
    releasePlayer()
    stopKeepAlive()
    super.onCleared()
  }
}
