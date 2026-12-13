package com.sahilrajput.pomodoro.ui.main

import com.sahilrajput.pomodoro.R

data class RunningRoutine(
  val id: String,
  val week: String,
  val runSeconds: Int,
  val walkSeconds: Int,
  val loops: Int,
  val name: String? = null
) {
  val displayName: String
    get() = name ?: "$week · ${formatDuration(runSeconds)} run / ${formatDuration(walkSeconds)} walk × $loops"

  private fun formatDuration(seconds: Int): String =
    if (seconds % 60 == 0) "${seconds / 60}m" else "${seconds}s"
}

object RunningRoutines {
  val all = listOf(
    RunningRoutine("week-1-125", "Week 1", 60, 120, 5),
    RunningRoutine("week-1-225", "Week 1", 120, 120, 5),
    RunningRoutine("week-1-324", "Week 1", 180, 120, 4),
    RunningRoutine("week-2-225", "Week 2 (current)", 120, 120, 5),
    RunningRoutine("week-2-325", "Week 2 (current)", 180, 120, 5),
    RunningRoutine("week-2-424", "Week 2 (current)", 240, 120, 4),
    RunningRoutine("week-3-325", "Week 3", 180, 120, 5),
    RunningRoutine("week-3-424", "Week 3", 240, 120, 4),
    RunningRoutine("week-3-525", "Week 3", 300, 120, 5),
    RunningRoutine("week-4-424", "Week 4", 240, 120, 4),
    RunningRoutine("week-4-525", "Week 4", 300, 120, 5),
    RunningRoutine("week-4-624", "Week 4", 360, 120, 4),
    RunningRoutine("week-5-525", "Week 5", 300, 120, 5),
    RunningRoutine("week-5-624", "Week 5", 360, 120, 4),
    RunningRoutine("week-5-725", "Week 5", 420, 120, 5),
    RunningRoutine("week-6-624", "Week 6", 360, 120, 4),
    RunningRoutine("week-6-725", "Week 6", 420, 120, 5),
    RunningRoutine("week-6-825", "Week 6", 480, 120, 5),
    RunningRoutine("test", "Test", 1, 1, 2, name = "Test")
  )
}

private const val FIVE_MINUTES_SECONDS = 5 * 60

internal sealed interface RunningRoutineStep {
  val label: String
  val loop: Int
}

internal data class RunningCueStep(
  override val label: String,
  override val loop: Int,
  val audioResource: Int
) : RunningRoutineStep

internal data class RunningIntervalStep(
  override val label: String,
  override val loop: Int,
  val durationSeconds: Int
) : RunningRoutineStep

internal fun buildRunningRoutineSteps(routine: RunningRoutine): List<RunningRoutineStep> = buildList {
  add(RunningCueStep("Brisk walk", 0, R.raw.brisk_walk))
  add(RunningIntervalStep("Brisk walk", 0, FIVE_MINUTES_SECONDS))
  repeat(routine.loops) { index ->
    val loop = index + 1
    add(RunningCueStep("Easy run", loop, R.raw.easy_run_now))
    add(RunningIntervalStep("Easy run", loop, routine.runSeconds))
    add(RunningCueStep("Walk", loop, R.raw.walk))
    add(RunningIntervalStep("Walk", loop, routine.walkSeconds))
  }
  add(RunningCueStep("Easy walk", 0, R.raw.easy_walk))
  add(RunningIntervalStep("Easy walk", 0, FIVE_MINUTES_SECONDS))
  add(RunningCueStep("Run completed", 0, R.raw.run_completed))
}
