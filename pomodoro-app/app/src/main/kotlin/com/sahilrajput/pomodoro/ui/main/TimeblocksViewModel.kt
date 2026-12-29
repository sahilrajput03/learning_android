package com.sahilrajput.pomodoro.ui.main

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.media.RingtoneManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.ContextCompat
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

data class PendingTimeblockSchedule(val timerId: String, val atMillis: Long, val scheduleDays: Set<Int>?)

data class TimeblocksUiState(
  val storageUri: String? = null,
  val folders: List<String> = listOf(""),
  val timers: List<Timeblock> = emptyList(),
  val timerSoundUri: String? = null,
  val scheduleSoundUri: String? = null,
  val timerSoundName: String = "Default alarm",
  val scheduleSoundName: String = "Default alarm",
  val isTimerSoundPlaying: Boolean = false,
  val alarmTimerIds: Set<String> = emptySet(),
  val alarmPauseSeconds: Int = 7,
  val isLoading: Boolean = false,
  val message: String? = null,
  val pendingSchedule: PendingTimeblockSchedule? = null
)

class TimeblocksViewModel(application: Application) : AndroidViewModel(application) {
  private val preferences = application.getSharedPreferences(PREFERENCES, Application.MODE_PRIVATE)
  private val storage = TimeblockStorage(application)
  private val storageMutex = Mutex()
  private var lastExpiredRefreshMillis = 0L
  private var hasLoadedStorageData = false
  private val pendingAlarmTimerIds = mutableSetOf<String>()
  private val dismissedAlarmTimerIds = mutableSetOf<String>()
  private var timerSoundPlayer: MediaPlayer? = null
  private var timerSoundPreviewRestartJob: Job? = null
  private val alarmStateReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      when (intent.action) {
        TimeblockAlarms.ACTION_STATE_CHANGED -> load()
        TimeblockAlarmSoundService.ACTION_STATE_CHANGED -> {
          val activeTimerIds = intent.getStringArrayListExtra(
            TimeblockAlarmSoundService.EXTRA_ACTIVE_TIMER_IDS
          )?.toSet().orEmpty()
          val dismissedTimerIds = intent.getStringArrayListExtra(
            TimeblockAlarmSoundService.EXTRA_DISMISSED_TIMER_IDS
          )?.toSet().orEmpty()
          pendingAlarmTimerIds.removeAll(dismissedTimerIds)
          dismissedAlarmTimerIds.addAll(dismissedTimerIds)
          dismissedAlarmTimerIds.removeAll(activeTimerIds)
          pendingAlarmTimerIds.addAll(activeTimerIds)
          _uiState.update {
            it.copy(
              alarmTimerIds = pendingAlarmTimerIds.toSet()
            )
          }
        }
      }
    }
  }
  private val _uiState = MutableStateFlow(
    TimeblocksUiState(
      storageUri = preferences.getString(KEY_STORAGE_URI, null),
      timerSoundUri = preferences.getString(KEY_TIMER_SOUND_URI, null),
      scheduleSoundUri = preferences.getString(KEY_SCHEDULE_SOUND_URI, null),
      timerSoundName = soundName(preferences.getString(KEY_TIMER_SOUND_URI, null), "Default alarm"),
      scheduleSoundName = soundName(preferences.getString(KEY_SCHEDULE_SOUND_URI, null), "Default alarm"),
      alarmTimerIds = TimeblockAlarmSoundService.activeTimerIds(application),
      alarmPauseSeconds = preferences.getInt(KEY_ALARM_PAUSE_SECONDS, DEFAULT_ALARM_PAUSE_SECONDS)
    )
  )
  val uiState: StateFlow<TimeblocksUiState> = _uiState.asStateFlow()
  private var ticker: Job? = null

  init {
    ContextCompat.registerReceiver(
      application,
      alarmStateReceiver,
      IntentFilter().apply {
        addAction(TimeblockAlarms.ACTION_STATE_CHANGED)
        addAction(TimeblockAlarmSoundService.ACTION_STATE_CHANGED)
      },
      ContextCompat.RECEIVER_NOT_EXPORTED
    )
    load(restoreAlarms = true)
    ticker = viewModelScope.launch {
      while (isActive) {
        delay(1000)
        refreshRunningCountdowns()
      }
    }
  }

  private fun dismissAlarmIndicator(timerId: String) {
    pendingAlarmTimerIds.remove(timerId)
    dismissedAlarmTimerIds.add(timerId)
    _uiState.update { it.copy(alarmTimerIds = pendingAlarmTimerIds.toSet()) }
  }

  fun setStorageFolder(uri: Uri) {
    try {
      getApplication<Application>().contentResolver.takePersistableUriPermission(
        uri,
        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      )
    } catch (error: SecurityException) {
      showMessage("Could not keep access to the selected folder: ${error.message ?: "permission denied"}")
      return
    }
    preferences.edit().putString(KEY_STORAGE_URI, uri.toString()).apply()
    hasLoadedStorageData = false
    _uiState.update { it.copy(storageUri = uri.toString(), isLoading = true, message = null) }
    load(restoreAlarms = true)
  }

  fun createTimer(
    durationSeconds: Int,
    repeat: Boolean,
    folder: String,
    name: String? = null,
    startImmediately: Boolean = false
  ) {
    if (durationSeconds <= 0) {
      showMessage("Timer duration must be at least one second.")
      return
    }
    mutateData(transform = { data ->
      val now = System.currentTimeMillis()
      val timer = Timeblock(
        name = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTimeblockName(data.timers.map { it.name }),
        durationSeconds = durationSeconds,
        repeat = repeat,
        folder = folder,
        endsAtMillis = if (startImmediately) now + durationSeconds * 1000L else null
      )
      data.copy(timers = listOf(timer) + data.timers)
    }, afterSave = { old, updated ->
      if (startImmediately) {
        val existingIds = old.timers.mapTo(mutableSetOf()) { it.id }
        updated.timers.firstOrNull { it.id !in existingIds }?.let {
          TimeblockAlarms.scheduleFinish(getApplication(), it, TimeblockAlarms.canScheduleExact(getApplication()))
        }
      }
    })
  }

  fun createStopwatch(folder: String, name: String? = null) {
    mutateData(transform = { data ->
      val stopwatch = Timeblock(
        name = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTimeblockName(data.timers.map { it.name }),
        durationSeconds = 0,
        remainingSeconds = 0,
        folder = folder,
        isStopwatch = true
      )
      data.copy(timers = listOf(stopwatch) + data.timers)
    })
  }

  fun createFolder(name: String, parent: String) {
    val cleanName = name.trim().trim('/')
    if (cleanName.isBlank() || cleanName.contains('/')) {
      showMessage("Enter a folder name without a slash.")
      return
    }
    val path = if (parent.isBlank()) cleanName else "$parent/$cleanName"
    mutateData(transform = { data ->
      if (path in data.folders) data else data.copy(folders = data.folders + path)
    })
  }

  fun renameFolder(folder: String, name: String): Boolean {
    val cleanName = name.trim().trim('/')
    if (cleanName.isBlank() || cleanName.contains('/')) {
      showMessage("Enter a folder name without a slash.")
      return false
    }
    val parent = folder.substringBeforeLast('/', "")
    val renamedFolder = if (parent.isBlank()) cleanName else "$parent/$cleanName"
    val folders = _uiState.value.folders
    if (folder !in folders) {
      showMessage("Folder no longer exists.")
      return false
    }
    if (renamedFolder != folder && renamedFolder in folders) {
      showMessage("A folder with that name already exists here.")
      return false
    }
    if (renamedFolder == folder) return true

    val oldPrefix = "$folder/"
    val newPrefix = "$renamedFolder/"
    mutateData(transform = { data ->
      data.copy(
        folders = data.folders.map { path ->
          when {
            path == folder -> renamedFolder
            path.startsWith(oldPrefix) -> newPrefix + path.removePrefix(oldPrefix)
            else -> path
          }
        },
        timers = data.timers.map { timer ->
          when {
            timer.folder == folder -> timer.copy(folder = renamedFolder)
            timer.folder.startsWith(oldPrefix) ->
              timer.copy(folder = newPrefix + timer.folder.removePrefix(oldPrefix))
            else -> timer
          }
        }
      )
    })
    return true
  }

  fun deleteFolder(folder: String) {
    if (folder.isBlank()) {
      showMessage("The root folder cannot be deleted.")
      return
    }
    val folderPrefix = "$folder/"
    val deletedTimerIds = _uiState.value.timers
      .filter { it.folder == folder || it.folder.startsWith(folderPrefix) }
      .map { it.id }
    if (_uiState.value.pendingSchedule?.timerId?.let { it in deletedTimerIds } == true) cancelPendingSchedule()
    mutateData(
      transform = { data ->
        data.copy(
          folders = data.folders.filterNot { it == folder || it.startsWith(folderPrefix) },
          timers = data.timers.filterNot { it.folder == folder || it.folder.startsWith(folderPrefix) }
        )
      },
      afterSave = { old, updated ->
        val remainingIds = updated.timers.mapTo(mutableSetOf()) { it.id }
        old.timers.filterNot { it.id in remainingIds }
          .forEach {
            TimeblockAlarms.cancel(getApplication(), it.id)
            TimeblockAlarmSoundService.stopTimer(getApplication(), it.id)
          }
      }
    )
  }

  fun renameTimer(timerId: String, name: String) {
    val cleanName = name.trim()
    if (cleanName.isBlank()) {
      showMessage("Timer name cannot be empty.")
      return
    }
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { if (it.id == timerId) it.copy(name = cleanName) else it })
    })
  }

  fun changeTimerDuration(timerId: String, durationSeconds: Int) {
    if (durationSeconds <= 0) {
      showMessage("Timer duration must be at least one second.")
      return
    }
    val now = System.currentTimeMillis()
    mutateData(
      transform = { data ->
        data.copy(timers = data.timers.map { timer ->
          if (timer.id != timerId) return@map timer
          when {
            timer.scheduledAtMillis != null ->
              timer.copy(durationSeconds = durationSeconds, remainingSeconds = durationSeconds)
            timer.endsAtMillis != null -> {
              val oldRemainingMillis = (timer.endsAtMillis - now).coerceAtLeast(0)
              val elapsedMillis = (timer.durationSeconds * 1000L - oldRemainingMillis)
                .coerceIn(0, timer.durationSeconds * 1000L)
              val newRemainingMillis = durationSeconds * 1000L - elapsedMillis
              if (newRemainingMillis <= 0) {
                timer.copy(durationSeconds = durationSeconds, remainingSeconds = 0, endsAtMillis = null)
              } else {
                timer.copy(
                  durationSeconds = durationSeconds,
                  remainingSeconds = ((newRemainingMillis + 999) / 1000).toInt(),
                  endsAtMillis = now + newRemainingMillis
                )
              }
            }
            timer.remainingSeconds in 1 until timer.durationSeconds -> {
              val elapsedSeconds = timer.durationSeconds - timer.remainingSeconds
              val remainingSeconds = (durationSeconds - elapsedSeconds).coerceAtLeast(0)
              timer.copy(durationSeconds = durationSeconds, remainingSeconds = remainingSeconds)
            }
            else -> timer.copy(durationSeconds = durationSeconds, remainingSeconds = durationSeconds)
          }
        })
      },
      afterSave = { _, updated ->
        TimeblockAlarms.cancel(getApplication(), timerId)
        updated.timers.firstOrNull { it.id == timerId }?.let { timer ->
          val exact = TimeblockAlarms.canScheduleExact(getApplication())
          if (timer.scheduledAtMillis != null) TimeblockAlarms.scheduleStart(getApplication(), timer, exact)
          if (timer.endsAtMillis != null) TimeblockAlarms.scheduleFinish(getApplication(), timer, exact)
        }
      }
    )
  }

  fun deleteTimer(timerId: String) {
    if (_uiState.value.pendingSchedule?.timerId == timerId) cancelPendingSchedule()
    mutateData(
      transform = { data -> data.copy(timers = data.timers.filterNot { it.id == timerId }) },
      afterSave = { _, _ ->
        TimeblockAlarms.cancel(getApplication(), timerId)
        TimeblockAlarmSoundService.stopTimer(getApplication(), timerId)
      }
    )
  }

  fun moveTimer(timerId: String, folder: String) {
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { if (it.id == timerId) it.copy(folder = folder) else it })
    })
  }

  fun setRepeat(timerId: String, repeat: Boolean) {
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { if (it.id == timerId) it.copy(repeat = repeat) else it })
    })
  }

  fun startTimer(timerId: String) {
    if (_uiState.value.timers.firstOrNull { it.id == timerId }?.isStopwatch == true) {
      mutateData(transform = { data ->
        val now = System.currentTimeMillis()
        data.copy(timers = data.timers.map { timer ->
          if (timer.id != timerId || !timer.isStopwatch || timer.stopwatchStartedAtMillis != null) timer
          else timer.copy(stopwatchStartedAtMillis = now)
        })
      })
      return
    }
    dismissAlarmIndicator(timerId)
    TimeblockAlarmSoundService.stopTimer(getApplication(), timerId)
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { timer ->
        if (timer.id != timerId) timer else {
          val remaining = timer.remainingSeconds.takeIf { it > 0 } ?: timer.durationSeconds
          timer.copy(
            remainingSeconds = remaining,
            endsAtMillis = System.currentTimeMillis() + remaining * 1000L
          )
        }
      })
    }, afterSave = { _, updated ->
      TimeblockAlarms.cancelFinish(getApplication(), timerId)
      updated.timers.firstOrNull { it.id == timerId }?.let {
        TimeblockAlarms.scheduleFinish(getApplication(), it, TimeblockAlarms.canScheduleExact(getApplication()))
      }
    })
  }

  fun pauseTimer(timerId: String) {
    if (_uiState.value.timers.firstOrNull { it.id == timerId }?.isStopwatch == true) {
      val now = System.currentTimeMillis()
      mutateData(transform = { data ->
        data.copy(timers = data.timers.map { timer ->
          if (timer.id != timerId || !timer.isStopwatch) timer else {
            val elapsed = timer.elapsedMillis + (timer.stopwatchStartedAtMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L)
            timer.copy(elapsedMillis = elapsed, stopwatchStartedAtMillis = null)
          }
        })
      })
      return
    }
    val now = System.currentTimeMillis()
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { timer ->
        if (timer.id != timerId || timer.endsAtMillis == null) timer else
          timer.copy(
            remainingSeconds = ((timer.endsAtMillis - now + 999) / 1000).toInt().coerceAtLeast(0),
            endsAtMillis = null
          )
      })
    }, afterSave = { _, _ -> TimeblockAlarms.cancelFinish(getApplication(), timerId) })
  }

  fun resetTimer(timerId: String) {
    if (_uiState.value.timers.firstOrNull { it.id == timerId }?.isStopwatch == true) {
      mutateData(transform = { data ->
        data.copy(timers = data.timers.map { timer ->
          if (timer.id == timerId) timer.copy(elapsedMillis = 0L, stopwatchStartedAtMillis = null) else timer
        })
      })
      return
    }
    dismissAlarmIndicator(timerId)
    TimeblockAlarmSoundService.stopTimer(getApplication(), timerId)
    val now = System.currentTimeMillis()
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { timer ->
        if (timer.id != timerId) timer else {
          val scheduledAt = timer.scheduledAtMillis?.let { existing ->
            if (existing <= now && timer.scheduleDays != null) {
              nextScheduledOccurrence(existing, timer.scheduleDays)
            } else existing
          }
          timer.copy(
            remainingSeconds = timer.durationSeconds,
            scheduledAtMillis = scheduledAt,
            endsAtMillis = null
          )
        }
      })
    }, afterSave = { _, updated ->
      updated.timers.firstOrNull { it.id == timerId }?.let { timer ->
        if (timer.scheduledAtMillis == null) {
          TimeblockAlarms.cancel(getApplication(), timerId)
        } else {
          TimeblockAlarms.cancelFinish(getApplication(), timerId)
          TimeblockAlarms.scheduleStart(
            getApplication(),
            timer,
            TimeblockAlarms.canScheduleExact(getApplication())
          )
        }
      }
    })
  }

  fun cancelScheduledTimer(timerId: String) {
    dismissAlarmIndicator(timerId)
    TimeblockAlarmSoundService.stopTimer(getApplication(), timerId)
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { timer ->
        if (timer.id == timerId) timer.copy(
          scheduledAtMillis = null,
          scheduleDays = null,
          endsAtMillis = null,
          remainingSeconds = timer.durationSeconds
        ) else timer
      })
    }, afterSave = { _, _ -> TimeblockAlarms.cancel(getApplication(), timerId) })
  }

  fun scheduleTimer(timerId: String, atMillis: Long, scheduleDays: Set<Int>? = null) {
    val scheduledAt = nextScheduledOccurrence(atMillis, scheduleDays)
    if (scheduledAt <= System.currentTimeMillis()) {
      showMessage("Choose a future time.")
      return
    }
    if (!TimeblockAlarms.canScheduleExact(getApplication())) {
      _uiState.update { it.copy(pendingSchedule = PendingTimeblockSchedule(timerId, scheduledAt, scheduleDays)) }
    } else {
      applySchedule(timerId, scheduledAt, scheduleDays, exact = true)
    }
  }

  private fun nextScheduledOccurrence(atMillis: Long, scheduleDays: Set<Int>?): Long {
    if (scheduleDays == null) return atMillis
    for (offset in 0..7) {
      val candidate = Calendar.getInstance().apply {
        timeInMillis = atMillis
        add(Calendar.DAY_OF_YEAR, offset)
      }
      if ((scheduleDays.isEmpty() || candidate.get(Calendar.DAY_OF_WEEK) in scheduleDays) &&
        candidate.timeInMillis > System.currentTimeMillis()
      ) return candidate.timeInMillis
    }
    return atMillis
  }

  fun continuePendingScheduleInexactly() {
    val pending = _uiState.value.pendingSchedule ?: return
    _uiState.update { it.copy(pendingSchedule = null) }
    applySchedule(pending.timerId, pending.atMillis, pending.scheduleDays, exact = false)
  }

  fun onResume() {
    refreshRunningCountdowns()
    load()
    val activeTimerIds = TimeblockAlarmSoundService.activeTimerIds(getApplication())
    pendingAlarmTimerIds.addAll(activeTimerIds)
    _uiState.update { it.copy(alarmTimerIds = pendingAlarmTimerIds.toSet()) }
    val pending = _uiState.value.pendingSchedule ?: return
    if (TimeblockAlarms.canScheduleExact(getApplication())) {
      _uiState.update { it.copy(pendingSchedule = null) }
      applySchedule(pending.timerId, pending.atMillis, pending.scheduleDays, exact = true)
    }
  }

  fun cancelPendingSchedule() {
    _uiState.update { it.copy(pendingSchedule = null) }
  }

  fun setTimerSound(uri: Uri?) = setSound(uri, KEY_TIMER_SOUND_URI, timerSound = true)
  fun setScheduleSound(uri: Uri?) = setSound(uri, KEY_SCHEDULE_SOUND_URI, timerSound = false)

  fun setAlarmPauseSeconds(seconds: Int) {
    if (seconds < 0) {
      showMessage("Pause between alarm repeats cannot be negative.")
      return
    }
    preferences.edit().putInt(KEY_ALARM_PAUSE_SECONDS, seconds).apply()
    _uiState.update { it.copy(alarmPauseSeconds = seconds, message = null) }
  }

  fun stopRepeatingAlarmSound(timerId: String) {
    dismissAlarmIndicator(timerId)
    TimeblockAlarms.stopAlarmSound(getApplication(), timerId)
  }

  fun testTimerSound() {
    stopTimerSound()
    _uiState.update { it.copy(isTimerSoundPlaying = true, message = null) }
    playTimerSoundPreview()
  }

  private fun playTimerSoundPreview() {
    if (!_uiState.value.isTimerSoundPlaying) return
    val application = getApplication<Application>()
    val soundUri = _uiState.value.timerSoundUri?.let(Uri::parse)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val player = MediaPlayer()
    timerSoundPlayer = player
    player.setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    )
    player.setOnPreparedListener { prepared ->
      if (timerSoundPlayer === prepared) {
        prepared.start()
      }
    }
    player.setOnCompletionListener { completed ->
      if (timerSoundPlayer === completed) {
        timerSoundPlayer = null
        completed.release()
        timerSoundPreviewRestartJob = viewModelScope.launch {
          delay(_uiState.value.alarmPauseSeconds * 1000L)
          playTimerSoundPreview()
        }
      }
    }
    player.setOnErrorListener { failed, _, _ ->
      if (timerSoundPlayer === failed) {
        timerSoundPlayer = null
        failed.release()
        _uiState.update { it.copy(isTimerSoundPlaying = false) }
        showMessage("Could not play the timer timeout sound.")
      }
      true
    }
    try {
      player.setDataSource(application, soundUri)
      player.prepareAsync()
    } catch (error: IOException) {
      failTimerSoundPreview(player, error)
    } catch (error: SecurityException) {
      failTimerSoundPreview(player, error)
    } catch (error: IllegalArgumentException) {
      failTimerSoundPreview(player, error)
    } catch (error: IllegalStateException) {
      failTimerSoundPreview(player, error)
    }
  }

  fun stopTimerSound() {
    timerSoundPreviewRestartJob?.cancel()
    timerSoundPreviewRestartJob = null
    val player = timerSoundPlayer
    timerSoundPlayer = null
    player?.release()
    _uiState.update { it.copy(isTimerSoundPlaying = false) }
  }

  fun clearMessage() {
    _uiState.update { it.copy(message = null) }
  }

  private fun setSound(uri: Uri?, key: String, timerSound: Boolean) {
    if (uri != null) {
      try {
        getApplication<Application>().contentResolver.takePersistableUriPermission(
          uri,
          android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
      } catch (error: SecurityException) {
        showMessage("Could not keep access to the selected sound: ${error.message ?: "permission denied"}")
        return
      }
    }
    if (timerSound) stopTimerSound()
    preferences.edit().putString(key, uri?.toString()).apply()
    val name = soundName(uri?.toString(), "Default alarm")
    _uiState.update {
      if (timerSound) it.copy(timerSoundUri = uri?.toString(), timerSoundName = name)
      else it.copy(scheduleSoundUri = uri?.toString(), scheduleSoundName = name)
    }
  }

  private fun load(restoreAlarms: Boolean = false) {
    val uri = _uiState.value.storageUri?.let(Uri::parse) ?: run {
      _uiState.update { it.copy(isLoading = false, folders = listOf(""), timers = emptyList()) }
      return
    }
    _uiState.update { it.copy(isLoading = !hasLoadedStorageData, message = null) }
    viewModelScope.launch {
      try {
        val data = withContext(Dispatchers.IO) { storageMutex.withLock { storage.load(uri) } }
        hasLoadedStorageData = true
        // Persisted remainingSeconds is only a snapshot. Recalculate active timers
        // from their deadline before publishing loaded data so resume never shows
        // the stale duration until the next ticker tick.
        val now = System.currentTimeMillis()
        val currentTimers = data.timers.map { timer ->
          if (timer.isStopwatch) {
            val startedAt = timer.stopwatchStartedAtMillis
            if (startedAt == null) timer else timer.copy(
              elapsedMillis = timer.elapsedMillis + (now - startedAt).coerceAtLeast(0L),
              stopwatchStartedAtMillis = now
            )
          } else {
            val endsAt = timer.endsAtMillis ?: return@map timer
            timer.copy(remainingSeconds = ((endsAt - now + 999) / 1000).toInt().coerceAtLeast(0))
          }
        }
        _uiState.update { it.copy(folders = data.folders, timers = currentTimers, isLoading = false) }
        if (restoreAlarms) {
          try {
            val exact = TimeblockAlarms.canScheduleExact(getApplication())
            data.timers.forEach { timer ->
              if (timer.scheduledAtMillis != null) TimeblockAlarms.scheduleStart(getApplication(), timer, exact)
              if (timer.endsAtMillis != null) TimeblockAlarms.scheduleFinish(getApplication(), timer, exact)
            }
          } catch (error: SecurityException) {
            showMessage("Could not restore a timer alarm: ${error.message ?: "permission denied"}")
          } catch (error: IllegalArgumentException) {
            showMessage("Could not restore a timer alarm: ${error.message ?: "invalid alarm"}")
          }
        }
      } catch (error: IOException) {
        showMessage("Could not load timers.json: ${error.message ?: "storage access failed"}")
        _uiState.update { it.copy(isLoading = false) }
      } catch (error: SecurityException) {
        showMessage("Could not access timers.json: ${error.message ?: "permission denied"}")
        _uiState.update { it.copy(isLoading = false) }
      } catch (error: org.json.JSONException) {
        showMessage("Could not read timers.json: ${error.message ?: "invalid JSON"}")
        _uiState.update { it.copy(isLoading = false) }
      } catch (error: IllegalArgumentException) {
        showMessage("Could not load timers.json: ${error.message ?: "invalid data"}")
        _uiState.update { it.copy(isLoading = false) }
      }
    }
  }

  private fun mutateData(
    transform: (TimeblockData) -> TimeblockData,
    afterSave: (TimeblockData, TimeblockData) -> Unit = { _, _ -> }
  ) {
    val uri = _uiState.value.storageUri?.let(Uri::parse) ?: run {
      showMessage("Choose a storage folder in Timeblocks settings first.")
      return
    }
    viewModelScope.launch {
      try {
        val (oldData, newData) = withContext(Dispatchers.IO) {
          storageMutex.withLock {
            val old = storage.load(uri)
            val new = transform(old)
            storage.save(uri, new)
            old to new
          }
        }
        _uiState.update { it.copy(folders = newData.folders, timers = newData.timers, message = null) }
        withContext(Dispatchers.IO) { afterSave(oldData, newData) }
      } catch (error: IOException) {
        showMessage("Could not save timers.json: ${error.message ?: "storage error"}")
      } catch (error: SecurityException) {
        showMessage("Could not update timer alarms or storage access: ${error.message ?: "permission denied"}")
      } catch (error: org.json.JSONException) {
        showMessage("Could not read timers.json: ${error.message ?: "invalid JSON"}")
      } catch (error: IllegalArgumentException) {
        showMessage("Could not update timer: ${error.message ?: "invalid data"}")
      }
    }
  }

  private fun applySchedule(timerId: String, atMillis: Long, scheduleDays: Set<Int>?, exact: Boolean) {
    mutateData(transform = { data ->
      data.copy(timers = data.timers.map { timer ->
        if (timer.id == timerId) timer.copy(
          scheduledAtMillis = atMillis,
          endsAtMillis = null,
          remainingSeconds = timer.durationSeconds,
          scheduleDays = scheduleDays
        ) else timer
      })
    }, afterSave = { _, updated ->
        TimeblockAlarms.cancel(getApplication(), timerId)
        updated.timers.firstOrNull { it.id == timerId }?.let { TimeblockAlarms.scheduleStart(getApplication(), it, exact) }
      })
  }

  private fun refreshRunningCountdowns() {
    val now = System.currentTimeMillis()
    val timers = _uiState.value.timers
    val expiredTimerIds = timers
      .filter { (it.endsAtMillis ?: Long.MAX_VALUE) <= now && it.id !in dismissedAlarmTimerIds }
      .mapTo(mutableSetOf()) { it.id }
    if (expiredTimerIds.isNotEmpty()) {
      pendingAlarmTimerIds.addAll(expiredTimerIds)
      _uiState.update { it.copy(alarmTimerIds = pendingAlarmTimerIds.toSet()) }
    }
    timers.forEach { timer ->
      if ((timer.endsAtMillis ?: Long.MIN_VALUE) > now) dismissedAlarmTimerIds.remove(timer.id)
    }
    if (timers.none { it.endsAtMillis != null || (it.isStopwatch && it.stopwatchStartedAtMillis != null) }) return
    val hasExpiredTimer = timers.any { (it.endsAtMillis ?: Long.MAX_VALUE) <= now }
    if (hasExpiredTimer && now - lastExpiredRefreshMillis >= 5000) {
      lastExpiredRefreshMillis = now
      load()
    }
    _uiState.update { state ->
      state.copy(timers = state.timers.map { timer ->
        if (timer.isStopwatch) {
          val startedAt = timer.stopwatchStartedAtMillis ?: return@map timer
          timer.copy(
            elapsedMillis = timer.elapsedMillis + (now - startedAt).coerceAtLeast(0L),
            stopwatchStartedAtMillis = now
          )
        } else {
          val endsAt = timer.endsAtMillis ?: return@map timer
          timer.copy(remainingSeconds = ((endsAt - now + 999) / 1000).toInt().coerceAtLeast(0))
        }
      })
    }
  }

  private fun soundName(uriString: String?, fallback: String): String {
    if (uriString == null) return fallback
    val uri = Uri.parse(uriString)
    return try {
      getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else uri.lastPathSegment
      } ?: uri.lastPathSegment ?: fallback
    } catch (_: Exception) {
      uri.lastPathSegment ?: fallback
    }
  }

  fun showMessage(message: String) {
    _uiState.update { it.copy(message = message) }
  }

  private fun failTimerSoundPreview(player: MediaPlayer, error: Exception) {
    if (timerSoundPlayer === player) {
      timerSoundPlayer = null
      player.release()
      timerSoundPreviewRestartJob?.cancel()
      timerSoundPreviewRestartJob = null
      _uiState.update { it.copy(isTimerSoundPlaying = false) }
      showMessage("Could not play the timer timeout sound: ${error.message ?: "audio unavailable"}")
    }
  }

  override fun onCleared() {
    ticker?.cancel()
    stopTimerSound()
    getApplication<Application>().unregisterReceiver(alarmStateReceiver)
    super.onCleared()
  }

  private companion object {
    const val PREFERENCES = "pomodoro_settings"
    const val KEY_STORAGE_URI = "timeblocks_storage_uri"
    const val KEY_TIMER_SOUND_URI = "timer_sound_uri"
    const val KEY_SCHEDULE_SOUND_URI = "schedule_sound_uri"
    const val KEY_ALARM_PAUSE_SECONDS = "timeblocks_alarm_pause_seconds"
    const val DEFAULT_ALARM_PAUSE_SECONDS = 7
  }
}
