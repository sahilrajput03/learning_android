package com.sahilrajput.pomodoro.ui.main

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.UUID

data class Timeblock(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val durationSeconds: Int,
  val remainingSeconds: Int = durationSeconds,
  val repeat: Boolean = false,
  val folder: String = "",
  val scheduledAtMillis: Long? = null,
  val endsAtMillis: Long? = null,
  val scheduleDays: Set<Int>? = null,
  val isStopwatch: Boolean = false,
  val elapsedMillis: Long = 0L,
  val stopwatchStartedAtMillis: Long? = null
)

internal data class TimeblockData(
  val folders: List<String> = listOf(""),
  val timers: List<Timeblock> = emptyList()
)

internal class TimeblockStorage(private val context: Context) {
  fun load(treeUri: Uri): TimeblockData {
    val file = timersFile(treeUri)
    val json = context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
      ?: throw IOException("Could not read timers.json")
    if (json.isBlank()) return TimeblockData()
    val root = JSONObject(json)
    val folders = root.optJSONArray("folders").toStringList().ifEmpty { listOf("") }
    val timers = root.getJSONArray("timers").let { array ->
      (0 until array.length()).map { index ->
        val item = array.getJSONObject(index)
        Timeblock(
          id = item.getString("id"),
          name = item.getString("name"),
          durationSeconds = item.getInt("durationSeconds"),
          remainingSeconds = item.getInt("remainingSeconds"),
          repeat = item.optBoolean("repeat"),
          folder = item.optString("folder"),
          scheduledAtMillis = item.optNullableLong("scheduledAtMillis"),
          endsAtMillis = item.optNullableLong("endsAtMillis"),
          scheduleDays = item.optJSONArray("scheduleDays")?.toIntSet(),
          isStopwatch = item.optBoolean("isStopwatch", false),
          elapsedMillis = item.optLong("elapsedMillis", 0L),
          stopwatchStartedAtMillis = item.optNullableLong("stopwatchStartedAtMillis")
        )
      }
    }
    return TimeblockData(folders = folders, timers = timers)
  }

  fun save(treeUri: Uri, data: TimeblockData) {
    val file = timersFile(treeUri)
    val root = JSONObject()
      .put("version", 1)
      .put("folders", JSONArray(data.folders.distinct().sorted()))
      .put("timers", JSONArray().apply {
        data.timers.forEach { timer ->
          put(
            JSONObject()
              .put("id", timer.id)
              .put("name", timer.name)
              .put("durationSeconds", timer.durationSeconds)
              .put("remainingSeconds", timer.remainingSeconds)
              .put("repeat", timer.repeat)
              .put("folder", timer.folder)
              .put("scheduledAtMillis", timer.scheduledAtMillis ?: JSONObject.NULL)
              .put("endsAtMillis", timer.endsAtMillis ?: JSONObject.NULL)
              .put("scheduleDays", timer.scheduleDays?.let { days ->
                JSONArray().apply { days.sorted().forEach { put(it) } }
              } ?: JSONObject.NULL)
              .put("isStopwatch", timer.isStopwatch)
              .put("elapsedMillis", timer.elapsedMillis)
              .put("stopwatchStartedAtMillis", timer.stopwatchStartedAtMillis ?: JSONObject.NULL)
          )
        }
      })
    context.contentResolver.openOutputStream(file.uri, "wt")?.bufferedWriter()?.use { it.write(root.toString(2)) }
      ?: throw IOException("Could not write timers.json")
  }

  private fun timersFile(treeUri: Uri): DocumentFile {
    val selectedFolder = DocumentFile.fromTreeUri(context, treeUri)
      ?: throw IOException("The selected folder is no longer available")
    if (!selectedFolder.isDirectory) throw IOException("The selected location is not a folder")
    return selectedFolder.findFile("timers.json")?.also {
      if (!it.isFile) throw IOException("timers.json exists but is not a file")
    } ?: selectedFolder.createFile("application/json", "timers.json")
      ?: throw IOException("Could not create timers.json")
  }

  private fun JSONArray?.toStringList(): List<String> =
    this?.let { array -> (0 until array.length()).map(array::getString) }.orEmpty()

  private fun JSONArray.toIntSet(): Set<Int> =
    (0 until length()).mapTo(mutableSetOf()) { getInt(it) }

  private fun JSONObject.optNullableLong(key: String): Long? =
    if (isNull(key) || !has(key)) null else getLong(key)
}

internal fun defaultTimeblockName(existingNames: Collection<String>, nowMillis: Long = System.currentTimeMillis()): String {
  val base = java.text.SimpleDateFormat("h:mm a, d MMM yyyy", Locale.getDefault())
    .format(java.util.Date(nowMillis))
    .replace("AM", "am")
    .replace("PM", "pm")
  if (base !in existingNames) return base
  var suffix = 1
  while ("$base ($suffix)" in existingNames) suffix++
  return "$base ($suffix)"
}
