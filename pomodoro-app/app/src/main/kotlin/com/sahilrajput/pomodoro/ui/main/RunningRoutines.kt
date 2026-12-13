package com.sahilrajput.pomodoro.ui.main

import com.sahilrajput.pomodoro.R

data class RunningRoutine(
  val id: String,
  val week: String,
  val runSeconds: Int,
  val walkSeconds: Int,
  val loops: Int,
  val day: Int? = null,
  val name: String? = null
) {
  val displayName: String
    get() = name ?: "$week${day?.let { " · Day $it" }.orEmpty()} · ${formatDuration(runSeconds)} run / ${formatDuration(walkSeconds)} walk × $loops"

  private fun formatDuration(seconds: Int): String =
    if (seconds % 60 == 0) "${seconds / 60}m" else "${seconds}s"
}

object RunningRoutines {
  val debugRoutine = RunningRoutine("test", "Test", 1, 1, 2, name = "Test")

  val all = listOf(
    RunningRoutine("week-1-125", "Week 1", 60, 120, 5, day = 1),
    RunningRoutine("week-1-225", "Week 1", 120, 120, 5, day = 2),
    RunningRoutine("week-1-324", "Week 1", 180, 120, 4, day = 3),
    RunningRoutine("week-2-225", "Week 2", 120, 120, 5, day = 1),
    RunningRoutine("week-2-325", "Week 2", 180, 120, 5, day = 2),
    RunningRoutine("week-2-424", "Week 2", 240, 120, 4, day = 3),
    RunningRoutine("week-3-325", "Week 3", 180, 120, 5, day = 1),
    RunningRoutine("week-3-424", "Week 3", 240, 120, 4, day = 2),
    RunningRoutine("week-3-525", "Week 3", 300, 120, 5, day = 3),
    RunningRoutine("week-4-424", "Week 4", 240, 120, 4, day = 1),
    RunningRoutine("week-4-525", "Week 4", 300, 120, 5, day = 2),
    RunningRoutine("week-4-624", "Week 4", 360, 120, 4, day = 3),
    RunningRoutine("week-5-525", "Week 5", 300, 120, 5, day = 1),
    RunningRoutine("week-5-624", "Week 5", 360, 120, 4, day = 2),
    RunningRoutine("week-5-725", "Week 5", 420, 120, 5, day = 3),
    RunningRoutine("week-6-624", "Week 6", 360, 120, 4, day = 1),
    RunningRoutine("week-6-725", "Week 6", 420, 120, 5, day = 2),
    RunningRoutine("week-6-825", "Week 6", 480, 120, 5, day = 3),
    RunningRoutine("week-7-725", "Week 7", 420, 120, 5, day = 1),
    RunningRoutine("week-7-824", "Week 7", 480, 120, 4, day = 2),
    RunningRoutine("week-7-925", "Week 7", 540, 120, 5, day = 3),
    RunningRoutine("week-8-824", "Week 8", 480, 120, 4, day = 1),
    RunningRoutine("week-8-925", "Week 8", 540, 120, 5, day = 2),
    RunningRoutine("week-8-1024", "Week 8", 600, 120, 4, day = 3),
    RunningRoutine("week-9-925", "Week 9", 540, 120, 5, day = 1),
    RunningRoutine("week-9-1024", "Week 9", 600, 120, 4, day = 2),
    RunningRoutine("week-9-1224", "Week 9", 720, 120, 4, day = 3),
    RunningRoutine("week-10-1024", "Week 10", 600, 120, 4, day = 1),
    RunningRoutine("week-10-1224", "Week 10", 720, 120, 4, day = 2),
    RunningRoutine("week-10-1524", "Week 10", 900, 120, 4, day = 3),
    RunningRoutine("week-11-1224", "Week 11", 720, 120, 4, day = 1),
    RunningRoutine("week-11-1524", "Week 11", 900, 120, 4, day = 2),
    RunningRoutine("week-11-2024", "Week 11", 1200, 120, 4, day = 3),
    RunningRoutine("week-12-1524", "Week 12", 900, 120, 4, day = 1),
    RunningRoutine("week-12-2024", "Week 12", 1200, 120, 4, day = 2),
    RunningRoutine("week-12-2524", "Week 12", 1500, 120, 4, day = 3)
  )
}

private const val FIVE_MINUTES_SECONDS = 5 * 60
private const val DEBUG_INTERVAL_SECONDS = 1

internal sealed interface RunningRoutineStep {
  val label: String
  val loop: Int
  val stageIndex: Int
}

internal data class RunningCueStep(
  override val label: String,
  override val loop: Int,
  override val stageIndex: Int,
  val audioResource: Int
) : RunningRoutineStep

internal data class RunningIntervalStep(
  override val label: String,
  override val loop: Int,
  override val stageIndex: Int,
  val durationSeconds: Int
) : RunningRoutineStep

internal fun buildRunningRoutineSteps(
  routine: RunningRoutine,
  debugMode: Boolean = false
): List<RunningRoutineStep> = buildList {
  val warmupAndCooldownSeconds = if (debugMode) DEBUG_INTERVAL_SECONDS else FIVE_MINUTES_SECONDS
  var stageIndex = 0
  add(RunningCueStep("Brisk walk", 0, stageIndex, R.raw.brisk_walk))
  add(RunningIntervalStep("Brisk walk", 0, stageIndex, warmupAndCooldownSeconds))
  stageIndex++
  repeat(routine.loops) { index ->
    val loop = index + 1
    add(RunningCueStep("Easy run", loop, stageIndex, R.raw.easy_run_now))
    add(RunningIntervalStep("Easy run", loop, stageIndex, routine.runSeconds))
    stageIndex++
    add(RunningCueStep("Walk", loop, stageIndex, R.raw.walk))
    add(RunningIntervalStep("Walk", loop, stageIndex, routine.walkSeconds))
    stageIndex++
  }
  add(RunningCueStep("Easy walk", 0, stageIndex, R.raw.easy_walk))
  add(RunningIntervalStep("Easy walk", 0, stageIndex, warmupAndCooldownSeconds))
  add(RunningCueStep("Run completed", 0, stageIndex, R.raw.run_completed))
}
