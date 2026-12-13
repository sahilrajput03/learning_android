package com.sahilrajput.pomodoro.ui.main

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

data class RunningRoutineLog(
  val id: String,
  val routineId: String,
  val routineName: String,
  val completedAtMillis: Long,
  val debugMode: Boolean
)

internal class RunningRoutineLogStore(context: Context) {
  private val context = context.applicationContext
  private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
  val selectedFolderUri: String? get() = preferences.getString(FOLDER_URI_KEY, null)

  fun selectedFolderName(): String? {
    val uriString = selectedFolderUri ?: return null
    val uri = Uri.parse(uriString)
    return try {
      DocumentFile.fromTreeUri(context, uri)?.name
    } catch (_: SecurityException) {
      null
    } ?: uri.lastPathSegment?.substringAfterLast(':')
  }

  fun load(): List<RunningRoutineLog> {
    val folderUri = selectedFolderUri?.let(Uri::parse)
    if (folderUri != null) return readFromFolder(folderUri)
    val serialized = preferences.getString(LOGS_KEY, null) ?: return emptyList()
    return parse(serialized)
  }

  fun setFolder(folderUri: Uri): List<RunningRoutineLog> {
    val currentLogs = load()
    val folderLogs = readFromFolder(folderUri)
    val combinedLogs = (folderLogs + currentLogs)
      .distinctBy { it.id }
      .sortedByDescending { it.completedAtMillis }
    writeToFolder(folderUri, combinedLogs)
    preferences.edit()
      .putString(FOLDER_URI_KEY, folderUri.toString())
      .remove(LOGS_KEY)
      .apply()
    return combinedLogs
  }

  fun add(log: RunningRoutineLog): List<RunningRoutineLog> {
    val logs = (load() + log).sortedByDescending { it.completedAtMillis }
    save(logs)
    return logs
  }

  fun delete(logId: String): List<RunningRoutineLog> {
    val logs = load().filterNot { it.id == logId }
    save(logs)
    return logs
  }

  private fun readFromFolder(folderUri: Uri): List<RunningRoutineLog> {
    val file = runningLogFile(folderUri, create = false) ?: return emptyList()
    val serialized = context.contentResolver.openInputStream(file.uri)
      ?.bufferedReader()
      ?.use { it.readText() }
      ?: throw IOException("Could not read running.json")
    if (serialized.isBlank()) return emptyList()
    return parse(serialized)
  }

  private fun writeToFolder(folderUri: Uri, logs: List<RunningRoutineLog>) {
    val file = runningLogFile(folderUri, create = true)
      ?: throw IOException("Could not create running.json")
    context.contentResolver.openOutputStream(file.uri, "wt")
      ?.bufferedWriter()
      ?.use { it.write(serialize(logs)) }
      ?: throw IOException("Could not write running.json")
  }

  private fun runningLogFile(folderUri: Uri, create: Boolean): DocumentFile? {
    val folder = DocumentFile.fromTreeUri(context, folderUri)
      ?: throw IOException("The selected log folder is unavailable")
    if (!folder.isDirectory) throw IOException("The selected log location is not a folder")
    val existingFile = folder.findFile(LOG_FILE_NAME)
    if (existingFile != null) {
      if (!existingFile.isFile) throw IOException("running.json exists but is not a file")
      return existingFile
    }
    if (!create) return null
    return folder.createFile("application/json", LOG_FILE_NAME)
      ?: throw IOException("Could not create running.json")
  }

  private fun parse(serialized: String): List<RunningRoutineLog> {
    val entries = JSONArray(serialized)
    return (0 until entries.length()).map { index ->
      val entry = entries.getJSONObject(index)
      RunningRoutineLog(
        id = entry.getString("id"),
        routineId = entry.getString("routineId"),
        routineName = entry.getString("routineName"),
        completedAtMillis = entry.getLong("completedAtMillis"),
        debugMode = entry.getBoolean("debugMode")
      )
    }.sortedByDescending { it.completedAtMillis }
  }

  private fun serialize(logs: List<RunningRoutineLog>): String =
    JSONArray().apply {
      logs.forEach { log ->
        put(
          JSONObject()
            .put("id", log.id)
            .put("routineId", log.routineId)
            .put("routineName", log.routineName)
            .put("completedAtMillis", log.completedAtMillis)
            .put("debugMode", log.debugMode)
        )
      }
    }.toString(2)

  private fun save(logs: List<RunningRoutineLog>) {
    val folderUri = selectedFolderUri?.let(Uri::parse)
    if (folderUri != null) {
      writeToFolder(folderUri, logs)
    } else {
      preferences.edit().putString(LOGS_KEY, serialize(logs)).apply()
    }
  }

  companion object {
    fun newLog(
      routine: RunningRoutine,
      completedAtMillis: Long,
      debugMode: Boolean
    ) = RunningRoutineLog(
      id = UUID.randomUUID().toString(),
      routineId = routine.id,
      routineName = routine.displayName,
      completedAtMillis = completedAtMillis,
      debugMode = debugMode
    )

    private const val PREFERENCES_NAME = "running_routine_logs"
    private const val LOGS_KEY = "completed_runs"
    private const val FOLDER_URI_KEY = "folder_uri"
    private const val LOG_FILE_NAME = "running.json"
  }
}

internal fun completedRunsForMode(
  logs: List<RunningRoutineLog>,
  debugMode: Boolean
): List<RunningRoutineLog> = logs.filter { it.debugMode == debugMode }
