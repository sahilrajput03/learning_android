package com.sahilrajput.pomodoro.ui.main

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.json.JSONException
import java.io.IOException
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
  val debugMode: Boolean = false,
  val completedRuns: List<RunningRoutineLog> = emptyList(),
  val logFolderUri: String? = null,
  val logFolderName: String? = null,
  val logStorageError: String? = null,
  val isActive: Boolean = false,
  val isRunning: Boolean = false,
  val currentStep: String = "Ready",
  val currentLoop: Int = 0,
  val currentStageNumber: Int = 0,
  val totalStages: Int = 0,
  val remainingSeconds: Int = 0,
  val message: String? = null
)

class RunningRoutineViewModel(application: Application) : AndroidViewModel(application) {
  private val logStore = RunningRoutineLogStore(application)
  private val initialLogLoad = loadInitialLogs()
  private val _uiState = MutableStateFlow(
    RunningRoutineUiState(
      completedRuns = initialLogLoad.logs,
      logFolderUri = logStore.selectedFolderUri,
      logFolderName = logStore.selectedFolderName(),
      logStorageError = initialLogLoad.error
    )
  )
  val uiState: StateFlow<RunningRoutineUiState> = _uiState.asStateFlow()
  private var steps: List<RunningRoutineStep> = emptyList()
  private var stepIndex = 0
  private var timerJob: Job? = null
  private var player: MediaPlayer? = null

  fun selectRoutine(routineId: String) {
    if (_uiState.value.isActive || _uiState.value.debugMode) return
    if (RunningRoutines.all.none { it.id == routineId }) {
      _uiState.update { it.copy(message = "That running routine is unavailable.") }
      return
    }
    _uiState.update {
      it.copy(
        selectedRoutineId = routineId,
        currentStep = "Ready",
        currentLoop = 0,
        currentStageNumber = 0,
        totalStages = 0,
        remainingSeconds = 0,
        message = null
      )
    }
  }

  fun setDebugMode(enabled: Boolean) {
    if (_uiState.value.isActive) return
    _uiState.update {
      it.copy(
        debugMode = enabled,
        currentStep = "Ready",
        currentLoop = 0,
        currentStageNumber = 0,
        totalStages = 0,
        remainingSeconds = 0,
        message = null
      )
    }
  }

  fun deleteCompletedRun(logId: String) {
    val completedRuns = try {
      logStore.delete(logId)
    } catch (error: IOException) {
      reportLogStorageError("Could not delete the completed run", error)
      return
    } catch (error: JSONException) {
      reportLogStorageError("Could not read the running log", error)
      return
    } catch (error: SecurityException) {
      reportLogStorageError("Could not access the running log", error)
      return
    }
    _uiState.update { it.copy(completedRuns = completedRuns, logStorageError = null) }
  }

  fun setLogFolder(folderUri: Uri) {
    val completedRuns = try {
      logStore.setFolder(folderUri)
    } catch (error: IOException) {
      reportLogStorageError("Could not save running.json", error)
      return
    } catch (error: JSONException) {
      reportLogStorageError("Could not read the existing running.json", error)
      return
    } catch (error: SecurityException) {
      reportLogStorageError("Could not access the selected folder", error)
      return
    }
    _uiState.update {
      it.copy(
        completedRuns = completedRuns,
        logFolderUri = folderUri.toString(),
        logFolderName = logStore.selectedFolderName(),
        logStorageError = null
      )
    }
  }

  fun showLogStorageError(message: String) {
    _uiState.update { it.copy(logStorageError = message) }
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
        currentStageNumber = 0,
        totalStages = 0,
        remainingSeconds = 0,
        message = "Routine stopped."
      )
    }
  }

  fun previousStage() {
    val state = _uiState.value
    if (!state.isActive || state.currentStageNumber <= 1) return
    seekToStage(state.currentStageNumber - 2)
  }

  fun nextStage() {
    val state = _uiState.value
    if (!state.isActive || state.currentStageNumber <= 0) return
    if (state.currentStageNumber >= state.totalStages) {
      finishRoutine()
      return
    }
    seekToStage(state.currentStageNumber)
  }

  private fun start() {
    val state = _uiState.value
    val routine = if (state.debugMode) {
      RunningRoutines.debugRoutine
    } else {
      RunningRoutines.all.first { it.id == state.selectedRoutineId }
    }
    steps = buildRunningRoutineSteps(routine, debugMode = state.debugMode)
    stepIndex = 0
    startKeepAlive()
    _uiState.update {
      it.copy(
        isActive = true,
        isRunning = true,
        currentStep = "Starting",
        currentLoop = 0,
        currentStageNumber = 0,
        totalStages = steps.last().stageIndex + 1,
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
      it.copy(
        currentStep = step.label,
        currentLoop = step.loop,
        currentStageNumber = step.stageIndex + 1,
        remainingSeconds = 0
      )
    }
  }

  private fun startInterval(step: RunningIntervalStep, seconds: Int) {
    timerJob?.cancel()
    val duration = seconds.takeIf { it > 0 } ?: step.durationSeconds
    _uiState.update {
      it.copy(
        currentStep = step.label,
        currentLoop = step.loop,
        currentStageNumber = step.stageIndex + 1,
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
    val state = _uiState.value
    if (!state.isActive) return
    val routine = if (state.debugMode) {
      RunningRoutines.debugRoutine
    } else {
      RunningRoutines.all.first { it.id == state.selectedRoutineId }
    }
    val completedRuns = saveCompletedRun(state, routine)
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
        currentStageNumber = it.totalStages,
        remainingSeconds = 0,
        completedRuns = completedRuns,
        message = "You are free now."
      )
    }
  }

  private fun saveCompletedRun(
    state: RunningRoutineUiState,
    routine: RunningRoutine
  ): List<RunningRoutineLog> {
    return try {
      logStore.add(
        RunningRoutineLogStore.newLog(
          routine = routine,
          completedAtMillis = System.currentTimeMillis(),
          debugMode = state.debugMode
        )
      ).also {
        _uiState.update { current -> current.copy(logStorageError = null) }
      }
    } catch (error: IOException) {
      reportLogStorageError("Routine completed, but could not save its log", error)
      state.completedRuns
    } catch (error: JSONException) {
      reportLogStorageError("Routine completed, but could not save its log", error)
      state.completedRuns
    } catch (error: SecurityException) {
      reportLogStorageError("Routine completed, but could not save its log", error)
      state.completedRuns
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
        currentStageNumber = 0,
        totalStages = 0,
        remainingSeconds = 0,
        message = "Couldn't play the \"$label\" audio cue."
      )
    }
  }

  private fun seekToStage(stageIndex: Int) {
    val targetStepIndex = steps.indexOfFirst { it.stageIndex == stageIndex }
    if (targetStepIndex < 0) {
      _uiState.update { it.copy(message = "Couldn't navigate to that routine stage.") }
      return
    }

    val wasRunning = _uiState.value.isRunning
    timerJob?.cancel()
    timerJob = null
    releasePlayer()
    stepIndex = targetStepIndex
    val step = steps[targetStepIndex]
    _uiState.update {
      it.copy(
        currentStep = step.label,
        currentLoop = step.loop,
        currentStageNumber = step.stageIndex + 1,
        remainingSeconds = (step as? RunningIntervalStep)?.durationSeconds ?: 0,
        message = null
      )
    }
    if (wasRunning) executeCurrentStep()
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

  private fun loadInitialLogs(): LogLoadResult {
    return try {
      LogLoadResult(logStore.load())
    } catch (error: IOException) {
      LogLoadResult(emptyList(), "Could not load running.json: ${error.message}")
    } catch (error: JSONException) {
      LogLoadResult(emptyList(), "Could not parse running.json: ${error.message}")
    } catch (error: SecurityException) {
      LogLoadResult(emptyList(), "Could not access the selected log folder: ${error.message}")
    }
  }

  private fun reportLogStorageError(action: String, error: Exception) {
    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    showLogStorageError("$action: $detail")
  }

  override fun onCleared() {
    timerJob?.cancel()
    releasePlayer()
    stopKeepAlive()
    super.onCleared()
  }

  private data class LogLoadResult(
    val logs: List<RunningRoutineLog>,
    val error: String? = null
  )
}
