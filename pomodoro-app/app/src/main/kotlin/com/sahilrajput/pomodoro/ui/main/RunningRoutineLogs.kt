package com.sahilrajput.pomodoro.ui.main

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class RunningRoutineLog(
  val id: String,
  val routineId: String,
  val routineName: String,
  val completedAtMillis: Long,
  val debugMode: Boolean
)

internal class RunningRoutineLogStore(context: Context) {
  private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

  fun load(): List<RunningRoutineLog> {
    val serialized = preferences.getString(LOGS_KEY, null) ?: return emptyList()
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

  fun add(log: RunningRoutineLog): List<RunningRoutineLog> =
    (load() + log).sortedByDescending { it.completedAtMillis }.also(::save)

  fun delete(logId: String): List<RunningRoutineLog> =
    load().filterNot { it.id == logId }.also(::save)

  private fun save(logs: List<RunningRoutineLog>) {
    val serialized = JSONArray().apply {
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
    }
    preferences.edit().putString(LOGS_KEY, serialized.toString()).apply()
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
  }
}

internal fun completedRunsForMode(
  logs: List<RunningRoutineLog>,
  debugMode: Boolean
): List<RunningRoutineLog> = logs.filter { it.debugMode == debugMode }
