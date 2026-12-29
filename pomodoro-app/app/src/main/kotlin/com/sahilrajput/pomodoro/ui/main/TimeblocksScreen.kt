package com.sahilrajput.pomodoro.ui.main

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun TimeblocksScreen(
  viewModel: TimeblocksViewModel,
  modifier: Modifier = Modifier
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val folderNameFocusRequester = remember { FocusRequester() }
  val renameFocusRequester = remember { FocusRequester() }
  var currentFolder by rememberSaveable { mutableStateOf("") }
  var showCreateTimer by rememberSaveable { mutableStateOf(false) }
  var showCreateFolder by rememberSaveable { mutableStateOf(false) }
  var createFolderName by rememberSaveable { mutableStateOf("") }
  var renameTimer by remember { mutableStateOf<Timeblock?>(null) }
  var renameValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var deleteFolder by remember { mutableStateOf<String?>(null) }
  var renameFolder by remember { mutableStateOf<String?>(null) }
  var renameFolderName by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var deleteTimer by remember { mutableStateOf<Timeblock?>(null) }
  var changeTimeTimer by remember { mutableStateOf<Timeblock?>(null) }
  var moveTimer by remember { mutableStateOf<Timeblock?>(null) }
  var scheduleTimer by remember { mutableStateOf<Timeblock?>(null) }
  var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  LaunchedEffect(showCreateFolder, renameFolder) {
    if (showCreateFolder || renameFolder != null) {
      folderNameFocusRequester.requestFocus()
      keyboardController?.show()
    }
  }
  LaunchedEffect(renameTimer?.id) {
    if (renameTimer != null) {
      renameFocusRequester.requestFocus()
      keyboardController?.show()
    }
  }
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted ->
    if (!granted) viewModel.showMessage("Notifications are disabled; scheduled timers may run without an alert.")
    pendingNotificationAction?.invoke()
    pendingNotificationAction = null
  }
  val lifecycleObserver = remember(viewModel) {
    LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) viewModel.onResume()
    }
  }
  DisposableEffect(lifecycleOwner, lifecycleObserver) {
    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
    onDispose { lifecycleOwner.lifecycle.removeObserver(lifecycleObserver) }
  }
  fun withNotificationPermission(action: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      pendingNotificationAction = action
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else action()
  }

  val childFolders = state.folders
    .filter { it.isNotBlank() && parentFolder(it) == currentFolder }
    .sorted()
  val visibleTimers = state.timers.filter { it.folder == currentFolder }
  Box(modifier = modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (state.storageUri == null) {
        Text(
          "Choose a folder in Timeblocks settings. The app creates timers.json directly inside it; Timeblocks folders are virtual and stored in that file.",
          style = MaterialTheme.typography.bodyMedium
        )
      } else {
        if (currentFolder.isNotEmpty()) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { currentFolder = parentFolder(currentFolder) }) { Text("Up") }
            Text(currentFolder, style = MaterialTheme.typography.bodyMedium)
          }
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { createFolderName = ""; showCreateFolder = true },
              modifier = Modifier.height(32.dp),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) { Text("New folder", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            Button(
              onClick = { showCreateTimer = true },
              modifier = Modifier.height(32.dp),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) { Text("New timer", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            OutlinedButton(
              onClick = { viewModel.createStopwatch(currentFolder) },
              modifier = Modifier.height(32.dp),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) { Text("New stopwatch", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            OutlinedButton(
              onClick = {
                if (state.isTimerSoundPlaying) viewModel.stopTimerSound() else viewModel.testTimerSound()
              },
              modifier = Modifier.height(32.dp),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
              Text(
                if (state.isTimerSoundPlaying) "Stop test" else "Test sound",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
              )
            }
          }
        }
        if (state.isLoading) {
          Text("Loading timers…", style = MaterialTheme.typography.bodyMedium)
        } else if (childFolders.isEmpty() && visibleTimers.isEmpty()) {
          Text("No timers here yet. Create a timer or folder.", style = MaterialTheme.typography.bodyMedium)
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            items(childFolders, key = { "folder:$it" }) { folder ->
              var showFolderOptions by remember(folder) { mutableStateOf(false) }
              Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    "📁  ${folder.substringAfterLast('/')}",
                    modifier = Modifier.weight(1f).clickable { currentFolder = folder }.padding(vertical = 12.dp),
                    fontWeight = FontWeight.Medium
                  )
                  Box {
                    IconButton(onClick = { showFolderOptions = true }) { Text("⋮") }
                    DropdownMenu(
                      expanded = showFolderOptions,
                      onDismissRequest = { showFolderOptions = false }
                    ) {
                      DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                          showFolderOptions = false
                          val name = folder.substringAfterLast('/')
                          renameFolderName = TextFieldValue(name, selection = TextRange(name.length))
                          renameFolder = folder
                        }
                      )
                      DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = { showFolderOptions = false; deleteFolder = folder }
                      )
                    }
                  }
                }
              }
            }
            items(visibleTimers, key = { it.id }) { timer ->
              TimeblockCard(
                timer = timer,
                folders = state.folders,
                onStart = { withNotificationPermission { viewModel.startTimer(timer.id) } },
                onPause = { viewModel.pauseTimer(timer.id) },
                onReset = { viewModel.resetTimer(timer.id) },
                onCancelSchedule = { viewModel.cancelScheduledTimer(timer.id) },
                onRepeatChanged = { viewModel.setRepeat(timer.id, it) },
                onChangeTime = { changeTimeTimer = timer },
                onRename = {
                  renameValue = TextFieldValue(timer.name, selection = TextRange(timer.name.length))
                  renameTimer = timer
                },
                onDelete = { deleteTimer = timer },
                onMove = { moveTimer = timer },
                onSchedule = { scheduleTimer = timer },
                isAlarmSoundActive = timer.id in state.alarmTimerIds,
                onStopAlarmSound = { viewModel.stopRepeatingAlarmSound(timer.id) }
              )
            }
          }
        }
      }
      state.message?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          TextButton(onClick = viewModel::clearMessage) { Text("Dismiss") }
        }
      }
    }
  }

  if (showCreateTimer) {
    NewTimeblockDialog(
      onDismiss = { showCreateTimer = false },
      onCreate = { name, seconds, repeat, startImmediately ->
        val create = {
          viewModel.createTimer(seconds, repeat, currentFolder, name, startImmediately)
        }
        if (startImmediately) withNotificationPermission(create) else create()
        showCreateTimer = false
      }
    )
  }
  if (showCreateFolder) {
    AlertDialog(
      onDismissRequest = { showCreateFolder = false },
      title = { Text("New folder") },
      text = {
        OutlinedTextField(
          value = createFolderName,
          onValueChange = { createFolderName = it },
          modifier = Modifier.focusRequester(folderNameFocusRequester),
          label = { Text("Folder name") },
          singleLine = true
        )
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.createFolder(createFolderName, currentFolder)
          showCreateFolder = false
        }) { Text("Create") }
      },
      dismissButton = { TextButton(onClick = { showCreateFolder = false }) { Text("Cancel") }
      }
    )
  }
  renameFolder?.let { folder ->
    AlertDialog(
      onDismissRequest = { renameFolder = null },
      title = { Text("Rename folder") },
      text = {
        OutlinedTextField(
          value = renameFolderName,
          onValueChange = { renameFolderName = it },
          modifier = Modifier.focusRequester(folderNameFocusRequester),
          label = { Text("Folder name") },
          singleLine = true,
          trailingIcon = {
            if (renameFolderName.text.isNotEmpty()) {
              IconButton(onClick = { renameFolderName = TextFieldValue("") }) {
                Text("×", style = MaterialTheme.typography.titleMedium)
              }
            }
          }
        )
      },
      confirmButton = {
        TextButton(onClick = {
          val oldPrefix = "$folder/"
          if (viewModel.renameFolder(folder, renameFolderName.text)) {
            val parent = parentFolder(folder)
            val cleanName = renameFolderName.text.trim().trim('/')
            val updatedFolder = if (parent.isBlank()) cleanName else "$parent/$cleanName"
            if (currentFolder == folder || currentFolder.startsWith(oldPrefix)) {
              currentFolder = updatedFolder + currentFolder.removePrefix(folder)
            }
            renameFolder = null
          }
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { renameFolder = null }) { Text("Cancel") } }
    )
  }
  deleteFolder?.let { folder ->
    AlertDialog(
      onDismissRequest = { deleteFolder = null },
      title = { Text("Delete folder?") },
      text = {
        Text("“${folder.substringAfterLast('/')}” and all timers and nested folders inside it will be permanently deleted.")
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.deleteFolder(folder)
          deleteFolder = null
        }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton(onClick = { deleteFolder = null }) { Text("Cancel") } }
    )
  }
  renameTimer?.let { timer ->
    AlertDialog(
      onDismissRequest = { renameTimer = null },
      title = { Text("Rename timer") },
      text = {
        OutlinedTextField(
          value = renameValue,
          onValueChange = { renameValue = it },
          modifier = Modifier.focusRequester(renameFocusRequester),
          label = { Text("Timer name") },
          singleLine = true,
          trailingIcon = {
            if (renameValue.text.isNotEmpty()) {
              IconButton(onClick = { renameValue = TextFieldValue("") }) {
                Text("×", style = MaterialTheme.typography.titleMedium)
              }
            }
          }
        )
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.renameTimer(timer.id, renameValue.text)
          renameTimer = null
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { renameTimer = null }) { Text("Cancel") } }
    )
  }
  changeTimeTimer?.let { timer ->
    ChangeTimeDialog(
      timer = timer,
      onDismiss = { changeTimeTimer = null },
      onSave = { durationSeconds ->
        viewModel.changeTimerDuration(timer.id, durationSeconds)
        changeTimeTimer = null
      }
    )
  }
  deleteTimer?.let { timer ->
    AlertDialog(
      onDismissRequest = { deleteTimer = null },
      title = { Text("Delete timer?") },
      text = { Text("“${timer.name}” will be permanently removed.") },
      confirmButton = {
        TextButton(onClick = {
          viewModel.deleteTimer(timer.id)
          deleteTimer = null
        }) { Text("Delete") }
      },
      dismissButton = { TextButton(onClick = { deleteTimer = null }) { Text("Cancel") } }
    )
  }
  moveTimer?.let { timer ->
    AlertDialog(
      onDismissRequest = { moveTimer = null },
      title = { Text("Move timer") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          state.folders.sorted().forEach { folder ->
            TextButton(
              onClick = {
                viewModel.moveTimer(timer.id, folder)
                moveTimer = null
              },
              modifier = Modifier.fillMaxWidth()
            ) { Text(if (folder.isBlank()) "All timers" else folder, modifier = Modifier.fillMaxWidth()) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { moveTimer = null }) { Text("Cancel") }
      }
    )
  }
  scheduleTimer?.let { timer ->
    ScheduleTimerDialog(
      timerName = timer.name,
      onDismiss = { scheduleTimer = null },
      onChooseDateTime = { scheduleDays ->
        scheduleTimer = null
        withNotificationPermission {
          showTimePicker(context) { atMillis ->
            viewModel.scheduleTimer(timer.id, atMillis, scheduleDays)
          }
        }
      }
    )
  }
  state.pendingSchedule?.let { pending ->
    AlertDialog(
      onDismissRequest = viewModel::cancelPendingSchedule,
      title = { Text("Allow exact alarms?") },
      text = { Text("Android needs special access to start this timer at the selected time. You can allow exact alarms in system settings or continue with a schedule that may be delayed.") },
      confirmButton = {
        TextButton(onClick = {
          try {
            context.startActivity(
              Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:${context.packageName}"))
            )
          } catch (error: Exception) {
            viewModel.showMessage("Could not open exact alarm settings: ${error.message ?: "settings unavailable"}")
          }
        }) { Text("Allow exact timing") }
      },
      dismissButton = {
        Row {
          TextButton(onClick = viewModel::cancelPendingSchedule) { Text("Cancel") }
          TextButton(onClick = viewModel::continuePendingScheduleInexactly) { Text("Use delayed") }
        }
      }
    )
  }
}

@Composable
private fun ScheduleTimerDialog(
  timerName: String,
  onDismiss: () -> Unit,
  onChooseDateTime: (Set<Int>?) -> Unit
) {
  var everyDay by remember { mutableStateOf(false) }
  val selectedDays = remember { mutableStateOf(setOf<Int>()) }
  val dayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Schedule timer") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Choose when “$timerName” should start.")
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .toggleable(
              value = everyDay,
              role = androidx.compose.ui.semantics.Role.Checkbox,
              onValueChange = { everyDay = it }
            ),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = everyDay, onCheckedChange = null)
          Text("Run every day")
        }
        if (!everyDay) {
          Text("Run on specific days")
          dayNames.forEachIndexed { index, name ->
            val day = index + 1
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                  value = day in selectedDays.value,
                  role = androidx.compose.ui.semantics.Role.Checkbox,
                  onValueChange = { checked ->
                    selectedDays.value = if (checked) selectedDays.value + day else selectedDays.value - day
                  }
                ),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Checkbox(
                checked = day in selectedDays.value,
                onCheckedChange = null
              )
              Text(name)
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onChooseDateTime(if (everyDay) emptySet() else selectedDays.value.takeIf { it.isNotEmpty() })
        },
        enabled = everyDay || selectedDays.value.isNotEmpty()
      ) { Text("Choose time") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

@Composable
private fun TimeblockCard(
  timer: Timeblock,
  folders: List<String>,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onReset: () -> Unit,
  onRepeatChanged: (Boolean) -> Unit,
  onChangeTime: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  onMove: () -> Unit,
  onSchedule: () -> Unit,
  onCancelSchedule: () -> Unit,
  isAlarmSoundActive: Boolean,
  onStopAlarmSound: () -> Unit
) {
  val timerButtonPadding = PaddingValues(horizontal = 11.76.dp, vertical = 3.92.dp)
  val isHighlighted = !isAlarmSoundActive && (
    timer.endsAtMillis != null || (timer.isStopwatch && timer.stopwatchStartedAtMillis != null)
  ) || isAlarmSoundActive
  var showOptions by remember(timer.id) { mutableStateOf(false) }
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (isAlarmSoundActive) {
        lerp(
          MaterialTheme.colorScheme.surface,
          MaterialTheme.colorScheme.error,
          0.55f
        )
      } else if (timer.endsAtMillis != null || (timer.isStopwatch && timer.stopwatchStartedAtMillis != null)) {
        lerp(
          MaterialTheme.colorScheme.surface,
          MaterialTheme.colorScheme.primary,
          0.72f
        )
      } else {
        CardDefaults.cardColors().containerColor
      }
    )
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(
        timer.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (isHighlighted) Color.White else Color.Unspecified
      )
      val isStopwatchRunning = timer.isStopwatch && timer.stopwatchStartedAtMillis != null
      val isActiveOrPausedOrFinished = if (timer.isStopwatch) {
        isStopwatchRunning || timer.elapsedMillis > 0L
      } else timer.endsAtMillis != null || timer.remainingSeconds < timer.durationSeconds
      Text(
        if (timer.isStopwatch) {
          formatStopwatchDuration(timer.elapsedMillis)
        } else when {
          timer.endsAtMillis != null ->
            "${formatDuration(timer.remainingSeconds)} / ${formatDuration(timer.durationSeconds)}"
          timer.remainingSeconds == 0 -> "Finished · ${formatDuration(timer.durationSeconds)}"
          timer.remainingSeconds < timer.durationSeconds ->
            "${formatDuration(timer.remainingSeconds)} / ${formatDuration(timer.durationSeconds)}"
          timer.scheduledAtMillis != null -> "Starts ${formatDateTime(timer.scheduledAtMillis)}"
          else -> formatDuration(timer.durationSeconds)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (isHighlighted) {
          Color.White
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        }
      )
      if (timer.scheduledAtMillis != null && isActiveOrPausedOrFinished) {
        Text(
          "Starts ${formatDateTime(timer.scheduledAtMillis)}",
          style = MaterialTheme.typography.bodySmall,
          color = if (isHighlighted) {
            Color.White.copy(alpha = 0.85f)
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          }
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        when {
          timer.isStopwatch && isStopwatchRunning -> Button(onClick = onPause, contentPadding = timerButtonPadding) { Text("Pause") }
          timer.isStopwatch -> Button(onClick = onStart, contentPadding = timerButtonPadding) { Text(if (timer.elapsedMillis > 0L) "Resume" else "Start") }
          timer.endsAtMillis != null -> Button(onClick = onPause, contentPadding = timerButtonPadding) { Text("Pause") }
          timer.remainingSeconds == 0 -> Button(onClick = onStart, contentPadding = timerButtonPadding) { Text("Start") }
          timer.remainingSeconds < timer.durationSeconds -> Button(onClick = onStart, contentPadding = timerButtonPadding) { Text("Resume") }
          timer.scheduledAtMillis != null -> {
            Button(onClick = onStart, contentPadding = timerButtonPadding) { Text("Start") }
            OutlinedButton(onClick = onCancelSchedule, contentPadding = timerButtonPadding) { Text("Cancel schedule") }
          }
          else -> Button(onClick = onStart, contentPadding = timerButtonPadding) { Text("Start") }
        }
        if (isActiveOrPausedOrFinished) {
          OutlinedButton(onClick = onReset, contentPadding = timerButtonPadding) {
            Text("Reset", color = if (isHighlighted) Color.White else Color.Unspecified)
          }
        }
        if (!timer.isStopwatch) Row(
          modifier = Modifier.padding(start = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          Text(
            "Repeat",
            style = MaterialTheme.typography.labelLarge,
            color = if (isHighlighted) Color.White else Color.Unspecified
          )
          Switch(checked = timer.repeat, onCheckedChange = onRepeatChanged)
        }
        Box {
          IconButton(onClick = { showOptions = true }) {
            Text("⋮", color = if (isHighlighted) Color.White else Color.Unspecified)
          }
          DropdownMenu(
            expanded = showOptions,
            onDismissRequest = { showOptions = false }
          ) {
            if (!timer.isStopwatch) DropdownMenuItem(
              text = { Text("Change time") },
              onClick = { showOptions = false; onChangeTime() }
            )
            DropdownMenuItem(
              text = { Text("Rename") },
              onClick = { showOptions = false; onRename() }
            )
            DropdownMenuItem(
              text = { Text("Move") },
              enabled = folders.isNotEmpty(),
              onClick = { showOptions = false; onMove() }
            )
            if (!timer.isStopwatch && timer.scheduledAtMillis == null) {
              DropdownMenuItem(
                text = { Text("Schedule") },
                onClick = { showOptions = false; onSchedule() }
              )
            } else if (!timer.isStopwatch) {
              DropdownMenuItem(
                text = { Text("Cancel schedule") },
                onClick = { showOptions = false; onCancelSchedule() }
              )
            }
            DropdownMenuItem(
              text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
              onClick = { showOptions = false; onDelete() }
            )
          }
        }
      }
      if (isAlarmSoundActive) {
        OutlinedButton(
          onClick = onStopAlarmSound,
          modifier = Modifier.fillMaxWidth()
        ) { Text("Stop timer sound") }
      }
    }
  }
}

@Composable
private fun ChangeTimeDialog(
  timer: Timeblock,
  onDismiss: () -> Unit,
  onSave: (durationSeconds: Int) -> Unit
) {
  var hours by rememberSaveable(timer.id) { mutableStateOf((timer.durationSeconds / 3600).toString()) }
  var minutes by rememberSaveable(timer.id) { mutableStateOf((timer.durationSeconds % 3600 / 60).toString()) }
  var seconds by rememberSaveable(timer.id) { mutableStateOf((timer.durationSeconds % 60).toString()) }
  val hoursValue = hours.toLongOrNull() ?: if (hours.isBlank()) 0 else null
  val minutesValue = minutes.toLongOrNull() ?: if (minutes.isBlank()) 0 else null
  val secondsValue = seconds.toLongOrNull() ?: if (seconds.isBlank()) 0 else null
  val totalSeconds = if (
    hoursValue == null || minutesValue == null || secondsValue == null ||
    hoursValue > Int.MAX_VALUE / 3600L || minutesValue > Int.MAX_VALUE / 60L ||
    secondsValue > Int.MAX_VALUE
  ) -1 else hoursValue * 3600 + minutesValue * 60 + secondsValue

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Change timer time") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DurationField("h", hours, { hours = it }, Modifier.weight(1f))
          DurationField("m", minutes, { minutes = it }, Modifier.weight(1f))
          DurationField("s", seconds, { seconds = it }, Modifier.weight(1f))
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(totalSeconds.toInt()) },
        enabled = totalSeconds in 1..Int.MAX_VALUE.toLong()
      ) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

@Composable
private fun NewTimeblockDialog(
  onDismiss: () -> Unit,
  onCreate: (name: String, durationSeconds: Int, repeat: Boolean, startImmediately: Boolean) -> Unit
) {
  val minutesFocusRequester = remember { FocusRequester() }
  val keyboardController = LocalSoftwareKeyboardController.current
  var name by rememberSaveable { mutableStateOf("") }
  var hours by rememberSaveable { mutableStateOf("") }
  var minutes by rememberSaveable { mutableStateOf("") }
  var seconds by rememberSaveable { mutableStateOf("") }
  var repeat by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    minutesFocusRequester.requestFocus()
    keyboardController?.show()
  }
  val hoursValue = hours.toLongOrNull() ?: if (hours.isBlank()) 0 else null
  val minutesValue = minutes.toLongOrNull() ?: if (minutes.isBlank()) 0 else null
  val secondsValue = seconds.toLongOrNull() ?: if (seconds.isBlank()) 0 else null
  val totalSeconds = if (
    hoursValue == null || minutesValue == null || secondsValue == null ||
    hoursValue > Int.MAX_VALUE / 3600L || minutesValue > Int.MAX_VALUE / 60L ||
    secondsValue > Int.MAX_VALUE
  ) -1 else hoursValue * 3600 + minutesValue * 60 + secondsValue
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New timer") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Timer name (optional)") },
          singleLine = true
        )
        Text("Duration")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DurationField("h", hours, { hours = it }, Modifier.weight(1f))
          DurationField(
            "m",
            minutes,
            { minutes = it },
            Modifier.weight(1f).focusRequester(minutesFocusRequester)
          )
          DurationField("s", seconds, { seconds = it }, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Repeat when finished", modifier = Modifier.weight(1f))
          Switch(checked = repeat, onCheckedChange = { repeat = it })
        }
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onCreate(name, totalSeconds.toInt(), repeat, false) },
          enabled = totalSeconds in 1..Int.MAX_VALUE.toLong()
        ) { Text("Add") }
        Button(
          onClick = { onCreate(name, totalSeconds.toInt(), repeat, true) },
          enabled = totalSeconds in 1..Int.MAX_VALUE.toLong()
        ) { Text("Start now") }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
  )
}

@Composable
private fun DurationField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
  OutlinedTextField(
    value = value,
    onValueChange = { entered -> if (entered.all(Char::isDigit)) onChange(entered) },
    modifier = modifier,
    label = { Text(label) },
    singleLine = true,
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number)
  )
}

@Composable
fun TimeblocksSettingsScreen(viewModel: TimeblocksViewModel, modifier: Modifier = Modifier) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var pickingTimerSound by remember { mutableStateOf(true) }
  var alarmPauseText by rememberSaveable(state.alarmPauseSeconds) {
    mutableStateOf(state.alarmPauseSeconds.toString())
  }
  val storagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
    if (uri != null) viewModel.setStorageFolder(uri)
  }
  val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      if (pickingTimerSound) viewModel.setTimerSound(uri) else viewModel.setScheduleSound(uri)
    }
  }
  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
    Text("Timer storage", style = MaterialTheme.typography.titleMedium)
    Text(
      if (state.storageUri == null) {
        "Choose where timers.json should live. It is created directly inside the selected folder. Timeblocks folders are virtual and stored in the JSON file."
      } else {
        "Saving all timers in the selected folder's timers.json"
      },
      style = MaterialTheme.typography.bodyMedium
    )
    OutlinedButton(onClick = { storagePicker.launch(null) }) {
      Text(if (state.storageUri == null) "Choose folder" else "Change folder")
    }
    Text("Timer sound", style = MaterialTheme.typography.titleMedium)
    Text(
      "Timer sound uses your Alarm volume. On POCO M4, adjust it using the third slider in the volume mixer.",
      style = MaterialTheme.typography.bodySmall,
      color = Color.Gray
    )
    Text(state.timerSoundName, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = {
        pickingTimerSound = true
        soundPicker.launch(arrayOf("audio/*"))
      }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Choose sound", maxLines = 1) }
      OutlinedButton(
        onClick = {
          if (state.isTimerSoundPlaying) viewModel.stopTimerSound() else viewModel.testTimerSound()
        },
        contentPadding = PaddingValues(horizontal = 8.dp)
      ) { Text(if (state.isTimerSoundPlaying) "Stop test" else "Test sound", maxLines = 1) }
      if (state.timerSoundUri != null) {
        OutlinedButton(
          onClick = { viewModel.setTimerSound(null) },
          contentPadding = PaddingValues(horizontal = 8.dp)
        ) { Text("Use default", maxLines = 1) }
      }
    }
    Text("Pause between repeat of Timer sound", style = MaterialTheme.typography.titleSmall)
    OutlinedTextField(
      value = alarmPauseText,
      modifier = Modifier.onFocusChanged { focusState ->
        if (!focusState.isFocused && alarmPauseText.isBlank()) {
          alarmPauseText = state.alarmPauseSeconds.toString()
        }
      },
      onValueChange = { value ->
        if (value.isEmpty() || value.all(Char::isDigit)) {
          alarmPauseText = value
          if (value.isNotEmpty()) {
            val seconds = value.toIntOrNull()
            if (seconds == null) viewModel.showMessage("Enter a valid pause in seconds.")
            else viewModel.setAlarmPauseSeconds(seconds)
          }
        }
      },
      label = { Text("Seconds") },
      supportingText = { Text("Silence between repeats; default is 7 seconds.") },
      singleLine = true,
      keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number)
    )
    Text("Schedule sound", style = MaterialTheme.typography.titleMedium)
    Text(state.scheduleSoundName, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = {
        pickingTimerSound = false
        soundPicker.launch(arrayOf("audio/*"))
      }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Choose sound", maxLines = 1) }
      if (state.scheduleSoundUri != null) {
        OutlinedButton(
          onClick = { viewModel.setScheduleSound(null) },
          contentPadding = PaddingValues(horizontal = 8.dp)
        ) { Text("Use default", maxLines = 1) }
      }
    }
    if (state.message != null) {
      Text(state.message.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
  }
}

private fun showTimePicker(context: android.content.Context, onSelected: (Long) -> Unit) {
  val initial = Calendar.getInstance().apply { add(Calendar.MINUTE, 1) }
  TimePickerDialog(
    context,
    { _, hour, minute ->
      val selected = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
      onSelected(selected.timeInMillis)
    },
    initial.get(Calendar.HOUR_OF_DAY),
    initial.get(Calendar.MINUTE),
    android.text.format.DateFormat.is24HourFormat(context)
  ).show()
}

private fun formatDuration(seconds: Int): String {
  val safe = seconds.coerceAtLeast(0)
  val hours = safe / 3600
  val minutes = safe % 3600 / 60
  val remainder = safe % 60
  return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainder)
  else "%02d:%02d".format(minutes, remainder)
}

private fun formatStopwatchDuration(elapsedMillis: Long): String {
  val totalSeconds = (elapsedMillis.coerceAtLeast(0L) / 1000L)
  val hours = totalSeconds / 3600
  val minutes = (totalSeconds % 3600) / 60
  val seconds = totalSeconds % 60
  return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
  else "%02d:%02d".format(minutes, seconds)
}

private fun formatDateTime(epochMillis: Long): String =
  SimpleDateFormat("h:mm a, d MMM yyyy", Locale.getDefault()).format(Date(epochMillis))

private fun parentFolder(folder: String): String = folder.substringBeforeLast('/', "")
