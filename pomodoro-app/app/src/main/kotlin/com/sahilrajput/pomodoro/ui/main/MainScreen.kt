package com.sahilrajput.pomodoro.ui.main

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sahilrajput.pomodoro.MainActivity
import com.sahilrajput.pomodoro.R
import com.sahilrajput.pomodoro.ui.theme.PomodoroAppTheme

@Composable
fun MainScreen(
  modifier: Modifier = Modifier,
  viewModel: MainScreenViewModel = viewModel(),
) {
  val recordingViewModel: RecordingViewModel = viewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) viewModel.syncMusicVolumeFromDevice()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  var musicFolderTarget by rememberSaveable { mutableStateOf(TimerPhase.Focus.name) }
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { }
  val audioPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (_: SecurityException) {
        // Some document providers only grant access for the current app session.
      }
      viewModel.setAlertSound(uri)
    }
  }
  val musicFolderPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (_: SecurityException) {
        // Some document providers only grant access for the current app session.
      }
      if (musicFolderTarget == TimerPhase.Focus.name) viewModel.setFocusMusicFolder(uri)
      else viewModel.setMusicFolder(uri)
    }
  }
  val recordingFolderPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
      } catch (_: SecurityException) {
        // Some document providers only grant access for the current app session.
      }
      viewModel.setRecordingFolder(uri)
    }
  }
  val recordingPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted -> if (granted) recordingViewModel.startRecording() }
  MainScreenContent(
    state = state,
    onStartPause = {
      if (
        !state.isRunning &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
      ) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
      viewModel.startPause()
    },
    onStartNextPhase = viewModel::startNextPhaseNow,
    onSetGradientSpeed = viewModel::setGradientAnimationSpeed,
    onSetMusicVolume = viewModel::setMusicVolume,
    onLongBreakIntervalChanged = viewModel::setLongBreakEvery,
    onAlertLoopDelayChanged = viewModel::setAlertLoopDelaySeconds,
    onStopAlert = viewModel::stopAlert,
    onReset = viewModel::reset,
    onSelectDuration = viewModel::selectFocusDuration,
    onSelectCustomDuration = viewModel::selectCustomFocusDuration,
    onSelectGradient = viewModel::setGradientStyle,
    onAutoStartChanged = viewModel::setAutoStart,
    onShortBreakMinutesChanged = viewModel::setShortBreakMinutes,
    onAlertSoundEnabledChanged = viewModel::setAlertSoundEnabled,
    onChooseAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
    onUseDefaultAudio = { viewModel.setAlertSound(null) },
    onTestAlertSound = viewModel::testAlertSound,
    onResetSessionData = viewModel::resetSessionData,
    onChooseMusicFolder = { phase ->
      musicFolderTarget = phase.name
      musicFolderPickerLauncher.launch(null)
    },
    onPlayPauseMusic = { phase ->
      if (phase == TimerPhase.Focus) viewModel.playPauseFocusMusic() else viewModel.playPauseBreakMusic()
    },
    onNextMusicTrack = { phase ->
      if (phase == TimerPhase.Focus) viewModel.nextFocusMusicTrack() else viewModel.nextMusicTrack()
    },
    onPreviousMusicTrack = { phase ->
      if (phase == TimerPhase.Focus) viewModel.previousFocusMusicTrack() else viewModel.previousMusicTrack()
    },
    onToggleShuffle = viewModel::toggleShuffle,
    recordingFolderUri = state.recordingFolderUri,
    onChooseRecordingFolder = { recordingFolderPickerLauncher.launch(null) },
    onStartRecording = {
      if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
        recordingViewModel.startRecording()
      } else {
        recordingPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    },
    onStopRecording = recordingViewModel::stopRecording,
    onPauseRecording = recordingViewModel::pauseRecording,
    onResumeRecording = recordingViewModel::resumeRecording,
    modifier = modifier
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreenContent(
  state: TimerUiState,
  onStartPause: () -> Unit,
  onStartNextPhase: () -> Unit,
  onSetGradientSpeed: (Float) -> Unit,
  onSetMusicVolume: (Float) -> Unit,
  onLongBreakIntervalChanged: (Int) -> Unit,
  onAlertLoopDelayChanged: (Int) -> Unit,
  onStopAlert: () -> Unit,
  onReset: () -> Unit,
  onSelectDuration: (Int) -> Unit,
  onSelectCustomDuration: (Int) -> Unit,
  onSelectGradient: (Int) -> Unit,
  onAutoStartChanged: (Boolean) -> Unit,
  onShortBreakMinutesChanged: (Int) -> Unit,
  onAlertSoundEnabledChanged: (Boolean) -> Unit,
  onChooseAudio: () -> Unit,
  onUseDefaultAudio: () -> Unit,
  onTestAlertSound: () -> Unit,
  onResetSessionData: () -> Unit,
  onChooseMusicFolder: (TimerPhase) -> Unit,
  onPlayPauseMusic: (TimerPhase) -> Unit,
  onNextMusicTrack: (TimerPhase) -> Unit,
  onPreviousMusicTrack: (TimerPhase) -> Unit,
  onToggleShuffle: () -> Unit,
  recordingFolderUri: String?,
  onChooseRecordingFolder: () -> Unit,
  onStartRecording: () -> Unit,
  onStopRecording: () -> Unit,
  onPauseRecording: () -> Unit,
  onResumeRecording: () -> Unit,
  modifier: Modifier = Modifier
) {
  val activity = LocalContext.current as? MainActivity
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var isFocusView by rememberSaveable { mutableStateOf(false) }
  var selectedTab by rememberSaveable { mutableStateOf(activity?.requestedTab ?: 0) }
  val requestedTab = activity?.requestedTab
  LaunchedEffect(requestedTab) {
    if (requestedTab != null) {
      selectedTab = requestedTab
      showSettings = false
      activity.consumeRequestedTab()
    }
  }
  val timeblocksViewModel: TimeblocksViewModel = viewModel()
  val runningRoutineViewModel: RunningRoutineViewModel = viewModel()
  val context = LocalContext.current
  val runningLogFolderPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree()
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        runningRoutineViewModel.setLogFolder(uri)
      } catch (error: SecurityException) {
        runningRoutineViewModel.showLogStorageError(
          "Could not keep access to the selected folder: ${error.message ?: "Permission denied."}"
        )
      }
    }
  }
  BackHandler(enabled = showSettings) { showSettings = false }
  BackHandler(enabled = isFocusView) { isFocusView = false }
  val deviceLockComponent = ComponentName(context, DeviceLockAccessibilityService::class.java)
  fun isDeviceLockAccessibilityEnabled(): Boolean {
    val enabledServices = Settings.Secure.getString(
      context.contentResolver,
      Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    return enabledServices.split(':').any {
      it == deviceLockComponent.flattenToString() ||
        it == deviceLockComponent.flattenToShortString()
    }
  }
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
  Scaffold(
    modifier = modifier,
    topBar = {
      if (!isFocusView) {
      CenterAlignedTopAppBar(
        title = {
          Text(
            if (showSettings) {
              when (selectedTab) {
                0 -> "Settings"
                1 -> "Recorder settings"
                2 -> "Timeblocks settings"
                else -> "Running settings"
              }
            } else when (selectedTab) {
              0 -> stringResource(R.string.app_name)
              1 -> "Recorder"
              2 -> "Timeblocks"
              else -> "Running"
            }
          )
        },
        navigationIcon = {
          if (showSettings) {
            IconButton(
              onClick = { showSettings = false },
              modifier = Modifier.semantics { contentDescription = "Back" }
            ) { Text("←", fontSize = 24.sp) }
          }
        },
        actions = {
          if (!showSettings) {
            IconButton(
              onClick = { showSettings = true },
              modifier = Modifier.semantics { contentDescription = "Settings" }
            ) { Text("⚙", fontSize = 22.sp) }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          titleContentColor = MaterialTheme.colorScheme.primary
        )
      )
      }
    }
  ) { padding ->
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
    if (!showSettings && !isFocusView) {
      PrimaryScrollableTabRow(
        selectedTabIndex = selectedTab,
        edgePadding = 0.dp,
        minTabWidth = 64.dp
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text("Pomodoro", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Recorder", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
        )
        Tab(
          selected = selectedTab == 2,
          onClick = { selectedTab = 2 },
          text = { Text("Timeblocks", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
        )
        Tab(
          selected = selectedTab == 3,
          onClick = { selectedTab = 3 },
          text = { Text("Running", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
        )
      }
    }
    if (showSettings) {
      if (selectedTab == 0) {
        SettingsContent(
          state = state,
          onSelectGradient = onSelectGradient,
          onSetGradientSpeed = onSetGradientSpeed,
          onLongBreakIntervalChanged = onLongBreakIntervalChanged,
          onAlertLoopDelayChanged = onAlertLoopDelayChanged,
          onAutoStartChanged = onAutoStartChanged,
          onShortBreakMinutesChanged = onShortBreakMinutesChanged,
          onAlertSoundEnabledChanged = onAlertSoundEnabledChanged,
          onChooseAudio = onChooseAudio,
          onUseDefaultAudio = onUseDefaultAudio,
          onTestAlertSound = onTestAlertSound,
          onResetSessionData = onResetSessionData,
          modifier = Modifier.weight(1f)
        )
      } else if (selectedTab == 1) {
        RecorderSettingsContent(
          storageFolderUri = recordingFolderUri,
          onChooseStorageFolder = onChooseRecordingFolder,
          modifier = Modifier.weight(1f)
        )
      } else if (selectedTab == 2) {
        TimeblocksSettingsScreen(timeblocksViewModel, modifier = Modifier.weight(1f))
      } else {
        RunningRoutineSettingsScreen(
          viewModel = runningRoutineViewModel,
          onChooseFolder = { runningLogFolderPickerLauncher.launch(null) },
          modifier = Modifier.weight(1f)
        )
      }
    } else if (selectedTab == 0) {
      TimerContent(
        state = state,
        isFocusView = isFocusView,
        onToggleFocusView = { isFocusView = !isFocusView },
        onStartPause = onStartPause,
        onStartNextPhase = onStartNextPhase,
        onStopAlert = onStopAlert,
        onReset = onReset,
        onSelectDuration = onSelectDuration,
        onSelectCustomDuration = onSelectCustomDuration,
        onSetMusicVolume = onSetMusicVolume,
        onChooseMusicFolder = onChooseMusicFolder,
        onPlayPauseMusic = onPlayPauseMusic,
        onNextMusicTrack = onNextMusicTrack,
        onPreviousMusicTrack = onPreviousMusicTrack,
        onToggleShuffle = onToggleShuffle,
        modifier = Modifier.weight(1f)
      )
    } else if (selectedTab == 1) {
      RecorderScreen(
        storageFolderUri = recordingFolderUri,
        onStartRecording = onStartRecording,
        onStopRecording = onStopRecording,
        onPauseRecording = onPauseRecording,
        onResumeRecording = onResumeRecording,
        modifier = Modifier.weight(1f)
      )
    } else if (selectedTab == 2) {
      TimeblocksScreen(timeblocksViewModel, modifier = Modifier.weight(1f))
    } else {
      RunningScreen(runningRoutineViewModel, modifier = Modifier.weight(1f))
    }
    }
    if (!isFocusView) Surface(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .offset(y = maxHeight * 0.60f - 14.dp)
        .size(28.dp)
        .clickable(
          onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isDeviceLockAccessibilityEnabled()) {
              if (!DeviceLockAccessibilityService.lockDevice()) {
                Toast.makeText(context, "Could not lock the device. Disable and re-enable Pomodoro in Accessibility settings.", Toast.LENGTH_LONG).show()
              }
            } else {
              Toast.makeText(
                context,
                "Enable Pomodoro screen locking in Accessibility settings.",
                Toast.LENGTH_LONG
              ).show()
              context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
          }
        )
        .semantics { contentDescription = "Lock screen" },
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primaryContainer,
      tonalElevation = 6.dp
    ) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("🔒", fontSize = 12.sp)
      }
    }
  }
  }
}

@Composable
private fun TimerContent(
  state: TimerUiState,
  isFocusView: Boolean,
  onToggleFocusView: () -> Unit,
  onStartPause: () -> Unit,
  onStartNextPhase: () -> Unit,
  onStopAlert: () -> Unit,
  onReset: () -> Unit,
  onSelectDuration: (Int) -> Unit,
  onSelectCustomDuration: (Int) -> Unit,
  onSetMusicVolume: (Float) -> Unit,
  onChooseMusicFolder: (TimerPhase) -> Unit,
  onPlayPauseMusic: (TimerPhase) -> Unit,
  onNextMusicTrack: (TimerPhase) -> Unit,
  onPreviousMusicTrack: (TimerPhase) -> Unit,
  onToggleShuffle: () -> Unit,
  modifier: Modifier = Modifier
) {
  var showCustomDurationDialog by rememberSaveable { mutableStateOf(false) }
  var customDurationInput by rememberSaveable { mutableStateOf("") }
  val sessionsTowardLongBreak = if (state.phase == TimerPhase.LongBreak) {
    state.longBreakEvery
  } else {
    state.completedFocusSessions % state.longBreakEvery
  }
  if (isFocusView) {
    Box(
      modifier = modifier.fillMaxSize()
        .background(animatedGradientBrush(state.gradientStyleIndex, state.gradientAnimationSpeed))
    ) {
      Text(
        if (state.phase == TimerPhase.Focus) "Focussing" else "Break",
        modifier = Modifier.align(Alignment.Center),
        color = Color.White,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Medium
      )
      OutlinedButton(
        onClick = onToggleFocusView,
        modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
      ) { Text("Exit focus view") }
    }
    return
  }
  val uriHandler = LocalUriHandler.current
  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(20.dp)
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      Text(
        "Tasks",
        modifier = Modifier.clickable { uriHandler.openUri("https://sahilrajput.com/home") },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.Underline)
      )
      Text(
        "Notes",
        modifier = Modifier.clickable { uriHandler.openUri("https://sahilrajput.com/file-explorer/") },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.Underline)
      )
    }
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text("Music", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = state.musicVolume,
          onValueChange = onSetMusicVolume,
          valueRange = 0f..1f,
          modifier = Modifier.weight(1f)
        )
        Text("${(state.musicVolume * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
      }
      Text(
        "* Linked to your device’s Music Volume.",
        style = MaterialTheme.typography.bodySmall,
        color = Color.LightGray,
        fontStyle = FontStyle.Italic
      )
    }
    Box(
      modifier = Modifier
        .size(250.dp)
        .clip(CircleShape)
        .background(animatedGradientBrush(state.gradientStyleIndex, state.gradientAnimationSpeed))
        .clickable(role = Role.Button, onClick = onStartPause)
        .semantics { contentDescription = "Timer ${formatTime(state.remainingSeconds)}. ${if (state.isRunning) "Tap to pause" else "Tap to start"}" },
      contentAlignment = Alignment.Center
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(formatTime(state.remainingSeconds), fontSize = 56.sp, fontWeight = FontWeight.Light, color = Color.White)
        Text(if (state.isRunning) "Tap to pause" else "Tap to start", style = MaterialTheme.typography.labelLarge, color = Color.White)
      }
      Text(
        "$sessionsTowardLongBreak/${state.longBreakEvery}",
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White
      )
    }
    Text(state.message, style = MaterialTheme.typography.bodyMedium)
    val canReset = state.isRunning || state.phase != TimerPhase.Focus || state.remainingSeconds != state.focusDurationSeconds
    val canStartNextPhase = state.isRunning
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (canReset) OutlinedButton(
        onClick = onReset,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
      ) { Text("Reset") }
      if (canStartNextPhase) {
        OutlinedButton(
          onClick = onStartNextPhase,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
          Text(if (state.phase == TimerPhase.Focus) "Start break" else "Start focusing")
        }
      }
      OutlinedButton(
        onClick = onToggleFocusView,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
      ) { Text("Focus view") }
    }
    if (state.isAlertPlaying) {
      Button(
        onClick = onStopAlert,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
      ) { Text("Stop ringing") }
    }
    SessionMusicControls(
      state = state,
      onChooseFolder = onChooseMusicFolder,
      onPlayPause = onPlayPauseMusic,
      onNext = onNextMusicTrack,
      onPrevious = onPreviousMusicTrack,
      onToggleShuffle = onToggleShuffle
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Text("Focus length", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
      listOf("45m" to 45, "25m" to 25, "1m" to 1).forEach { (label, minutes) ->
        val isSelected = state.focusDurationSeconds == minutes * 60
        val buttonModifier = Modifier.height(36.dp)
        if (isSelected) {
          Button(
            onClick = { onSelectDuration(minutes) },
            enabled = state.phase == TimerPhase.Focus && !state.isRunning,
            modifier = buttonModifier,
            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
          ) { Text(label, maxLines = 1) }
        } else {
          OutlinedButton(
            onClick = { onSelectDuration(minutes) },
            enabled = state.phase == TimerPhase.Focus && !state.isRunning,
            modifier = buttonModifier,
            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
          ) { Text(label, maxLines = 1) }
        }
      }
      OutlinedButton(
        onClick = { customDurationInput = ""; showCustomDurationDialog = true },
        enabled = state.phase == TimerPhase.Focus && !state.isRunning,
        modifier = Modifier.height(36.dp),
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)
      ) { Text("Custom", maxLines = 1) }
    }

    Spacer(Modifier.height(4.dp))
    Text("${state.completedFocusSessions} focus sessions today", style = MaterialTheme.typography.titleMedium)
  }
  if (showCustomDurationDialog) {
    AlertDialog(
      onDismissRequest = { showCustomDurationDialog = false },
      title = { Text("Custom focus length") },
      text = {
        val focusRequester = remember { FocusRequester() }
        val keyboardController = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
          focusRequester.requestFocus()
          keyboardController?.show()
        }
        OutlinedTextField(
          value = customDurationInput,
          onValueChange = { value -> customDurationInput = value.filter(Char::isDigit).take(3) },
          label = { Text("Minutes (1–180)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.focusRequester(focusRequester)
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            customDurationInput.toIntOrNull()?.let(onSelectCustomDuration)
            showCustomDurationDialog = false
          },
          enabled = customDurationInput.toIntOrNull() in 1..180
        ) { Text("Set") }
      },
      dismissButton = {
        TextButton(onClick = { showCustomDurationDialog = false }) { Text("Cancel") }
      }
    )
  }
}

@Composable
private fun SessionMusicControls(
  state: TimerUiState,
  onChooseFolder: (TimerPhase) -> Unit,
  onPlayPause: (TimerPhase) -> Unit,
  onNext: (TimerPhase) -> Unit,
  onPrevious: (TimerPhase) -> Unit,
  onToggleShuffle: () -> Unit
) {
  val isFocus = state.phase == TimerPhase.Focus
  val tracks = if (isFocus) state.focusMusicTracks else state.musicTracks
  val folderUri = if (isFocus) state.focusMusicFolderUri else state.musicFolderUri
  val trackIndex = if (isFocus) state.currentFocusMusicTrackIndex else state.currentMusicTrackIndex
  val positionMs = if (isFocus) state.focusMusicPositionMs else state.musicPositionMs
  val durationMs = if (isFocus) state.focusMusicDurationMs else state.musicDurationMs
  val isPlaying = if (isFocus) state.isFocusMusicPlaying else state.isMusicPlaying
  val isLoading = if (isFocus) state.isFocusMusicLoading else state.isMusicLoading
  val isLibraryLoading = if (isFocus) state.isFocusMusicLibraryLoading else state.isMusicLibraryLoading
  Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(if (isFocus) "Pomodoro music" else "Break music", style = MaterialTheme.typography.titleSmall)
      when {
        isLibraryLoading -> Text("Scanning music folder…", style = MaterialTheme.typography.bodySmall)
        tracks.isNotEmpty() -> {
          val safeTrackIndex = trackIndex.coerceIn(0, tracks.lastIndex)
          Text("${safeTrackIndex + 1} / ${tracks.size} · ${tracks[safeTrackIndex].name}", style = MaterialTheme.typography.bodySmall)
        }
        folderUri == null -> Text("Choose a local folder with music files", style = MaterialTheme.typography.bodySmall)
        else -> Text("No supported music files found in this folder", style = MaterialTheme.typography.bodySmall)
      }
      if (durationMs > 0) {
        Text(
          "${formatTime(positionMs / 1000)} / ${formatTime(durationMs / 1000)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { onChooseFolder(state.phase) }) {
          Text(if (folderUri == null) "Choose music folder" else "Change folder")
        }
        OutlinedButton(
          onClick = onToggleShuffle,
          enabled = tracks.isNotEmpty() && !isLibraryLoading
        ) {
          Text(if (state.shuffleEnabled) "Shuffle: On" else "Shuffle: Off")
        }
      }
      if (tracks.isNotEmpty()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = { onPrevious(state.phase) },
            enabled = !isLoading,
            modifier = Modifier.semantics { contentDescription = "Previous track" }
          ) { Text("⏮", fontSize = 24.sp) }
          IconButton(
            onClick = { onPlayPause(state.phase) },
            enabled = !isLoading && !state.isAlertPlaying,
            modifier = Modifier.semantics { contentDescription = if (isPlaying) "Pause music" else "Play music" }
          ) {
            if (isPlaying) {
              Text("Ⅱ", fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
            } else {
              Text("▶", fontSize = 28.sp)
            }
          }
          IconButton(
            onClick = { onNext(state.phase) },
            enabled = !isLoading,
            modifier = Modifier.semantics { contentDescription = "Next track" }
          ) { Text("⏭", fontSize = 24.sp) }
        }
      }
    }
  }
}

@Composable
private fun SettingsContent(
  state: TimerUiState,
  onSelectGradient: (Int) -> Unit,
  onSetGradientSpeed: (Float) -> Unit,
  onLongBreakIntervalChanged: (Int) -> Unit,
  onAutoStartChanged: (Boolean) -> Unit,
  onShortBreakMinutesChanged: (Int) -> Unit,
  onAlertSoundEnabledChanged: (Boolean) -> Unit,
  onAlertLoopDelayChanged: (Int) -> Unit,
  onChooseAudio: () -> Unit,
  onUseDefaultAudio: () -> Unit,
  onTestAlertSound: () -> Unit,
  onResetSessionData: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val versionName = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unknown"
  } catch (_: Exception) {
    "Unknown"
  }
  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp)
  ) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text("Timer appearance", style = MaterialTheme.typography.titleSmall)
        GradientStyleSelector(state.gradientStyleIndex, state.gradientAnimationSpeed, onSelectGradient)
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          Box(
            modifier = Modifier.size(92.dp).clip(CircleShape)
              .background(animatedGradientBrush(state.gradientStyleIndex, state.gradientAnimationSpeed)),
            contentAlignment = Alignment.Center
          ) {
            Text("Preview", color = Color.White, style = MaterialTheme.typography.labelMedium)
          }
          Column(modifier = Modifier.weight(1f)) {
            Text("Circle animation speed", style = MaterialTheme.typography.labelLarge)
            Text("${"%.1f".format(state.gradientAnimationSpeed)}x", style = MaterialTheme.typography.bodySmall)
            Slider(
              value = state.gradientAnimationSpeed,
              onValueChange = onSetGradientSpeed,
              valueRange = 0.5f..3f,
              steps = 4
            )
          }
        }
      }
    }
    PreferenceSwitch(
      title = "Auto-start next session",
      description = "Start the next focus or break automatically",
      checked = state.autoStartNext,
      onCheckedChange = onAutoStartChanged
    )
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text("Long break frequency", style = MaterialTheme.typography.titleSmall)
        Text(
          "A long break follows every ${state.longBreakEvery} focus sessions.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
          value = state.longBreakEvery.toFloat(),
          onValueChange = { onLongBreakIntervalChanged(it.toInt()) },
          valueRange = 1f..12f,
          steps = 10
        )
      }
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Short break duration", style = MaterialTheme.typography.titleSmall)
          Text("${state.shortBreakMinutes} min", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          OutlinedButton(
            onClick = { onShortBreakMinutesChanged(state.shortBreakMinutes - 1) },
            enabled = state.shortBreakMinutes > 1
          ) { Text("−") }
          OutlinedButton(
            onClick = { onShortBreakMinutesChanged(state.shortBreakMinutes + 1) },
            enabled = state.shortBreakMinutes < 30
          ) { Text("+") }
        }
      }
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Alert sound", style = MaterialTheme.typography.titleSmall)
            Text("Play a sound when a timer ends", style = MaterialTheme.typography.bodySmall)
          }
          Switch(checked = state.alertSoundEnabled, onCheckedChange = onAlertSoundEnabledChanged)
        }
        Text(
          "Alert sound uses your Alarm volume. On POCO M4, adjust it using the third slider in the volume mixer.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(state.alertSoundName, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onChooseAudio,
            contentPadding = PaddingValues(horizontal = 8.dp)
          ) { Text("Choose audio", maxLines = 1) }
          OutlinedButton(
            onClick = onTestAlertSound,
            contentPadding = PaddingValues(horizontal = 8.dp)
          ) {
            Text(if (state.isAlertPlaying) "Stop test" else "Test sound", maxLines = 1)
          }
          if (state.alertSoundUri != null) {
            OutlinedButton(
              onClick = onUseDefaultAudio,
              contentPadding = PaddingValues(horizontal = 8.dp)
            ) { Text("Use default", maxLines = 1) }
          }
        }
        Text(
          "Delay between alert repeats: ${state.alertLoopDelaySeconds} sec",
          style = MaterialTheme.typography.bodySmall
        )
        Slider(
          value = state.alertLoopDelaySeconds.toFloat(),
          onValueChange = { onAlertLoopDelayChanged(it.toInt()) },
          valueRange = 0f..10f,
          steps = 9
        )
      }
    }
    OutlinedButton(
      onClick = {
        try {
          context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: ActivityNotFoundException) {
          Toast.makeText(context, "Developer options are unavailable on this device.", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
          Toast.makeText(context, "Could not open Developer options.", Toast.LENGTH_SHORT).show()
        }
      }
    ) { Text("Developer options") }
    OutlinedButton(onClick = onResetSessionData) { Text("Reset session data") }
    Text(
      text = "Version $versionName",
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
      textAlign = TextAlign.Center,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@Composable
private fun GradientStyleSelector(
  selectedStyle: Int,
  animationSpeed: Float,
  onSelectStyle: (Int) -> Unit
) {
  val styleNames = listOf("Sunset", "Ocean", "Aurora")
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Text("Color", style = MaterialTheme.typography.labelMedium)
    styleNames.forEachIndexed { index, name ->
      val selected = index == selectedStyle
      Row(
        modifier = Modifier
          .toggleable(
            value = selected,
            role = Role.RadioButton,
            onValueChange = { onSelectStyle(index) }
          )
          .semantics { contentDescription = "$name animated timer color" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Box(
          modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(animatedGradientBrush(index, animationSpeed))
            .border(
              width = if (selected) 2.dp else 1.dp,
              color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f),
              shape = CircleShape
            )
        )
        Text(name, style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
private fun animatedGradientBrush(styleIndex: Int, animationSpeed: Float): Brush {
  val colors = when (styleIndex) {
    1 -> listOf(Color(0xFF0369A1), Color(0xFF0F766E), Color(0xFF1D4ED8))
    2 -> listOf(Color(0xFF22C55E), Color(0xFF7C3AED), Color(0xFFEC4899))
    else -> listOf(Color(0xFFBE123C), Color(0xFF9D174D), Color(0xFF7E22CE))
  }
  val transition = rememberInfiniteTransition(label = "timer-gradient-$styleIndex")
  val animation = infiniteRepeatable<Color>(
    animation = tween(durationMillis = (2800f / animationSpeed).toInt().coerceAtLeast(1), easing = LinearEasing),
    repeatMode = RepeatMode.Reverse
  )
  val first by transition.animateColor(colors[0], colors[1], animation, label = "gradient-first")
  val second by transition.animateColor(colors[1], colors[2], animation, label = "gradient-second")
  val third by transition.animateColor(colors[2], colors[0], animation, label = "gradient-third")
  return Brush.linearGradient(
    colors = listOf(first, second, third, first),
    start = Offset.Zero,
    end = Offset(500f, 500f)
  )
}

private fun formatTime(seconds: Int): String = "%02d:%02d".format(seconds / 60, seconds % 60)

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun MainScreenPreview() {
  PomodoroAppTheme {
    MainScreenContent(
      state = TimerUiState(),
      onStartPause = {}, onStartNextPhase = {}, onSetGradientSpeed = {}, onSetMusicVolume = {}, onLongBreakIntervalChanged = {}, onStopAlert = {}, onReset = {}, onSelectDuration = {}, onSelectCustomDuration = {}, onSelectGradient = {},
      onAutoStartChanged = {}, onShortBreakMinutesChanged = {}, onAlertSoundEnabledChanged = {}, onAlertLoopDelayChanged = {},
      onChooseAudio = {}, onUseDefaultAudio = {}, onTestAlertSound = {}, onResetSessionData = {}, onChooseMusicFolder = {},
      onPlayPauseMusic = {}, onNextMusicTrack = {}, onPreviousMusicTrack = {}, onToggleShuffle = {},
      recordingFolderUri = null, onChooseRecordingFolder = {}, onStartRecording = {}, onStopRecording = {},
      onPauseRecording = {}, onResumeRecording = {}
    )
  }
}

@Composable
private fun PreferenceSwitch(
  title: String,
  description: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit
) {
  Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(description, style = MaterialTheme.typography.bodySmall)
      }
      Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
  }
}
