package com.sahilrajput.pomodoro.ui.main

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Test

class RunningRoutinesTest {
  @Test
  fun presets_includeAllTwelveWeeksAndKeepTestSeparate() {
    assertEquals(36, RunningRoutines.all.size)
    assertEquals(36, RunningRoutines.all.map { it.id }.distinct().size)
    (1..12).forEach { week ->
      assertEquals(
        listOf(1, 2, 3),
        RunningRoutines.all.filter { it.week == "Week $week" }.map { it.day }
      )
    }
    assertTrue(RunningRoutines.all.none { it.id == RunningRoutines.debugRoutine.id })
    assertEquals("Test", RunningRoutines.debugRoutine.displayName)
    assertEquals(1, RunningRoutines.debugRoutine.runSeconds)
    assertEquals(1, RunningRoutines.debugRoutine.walkSeconds)
    assertEquals(2, RunningRoutines.debugRoutine.loops)
    assertEquals("Week 2", RunningRoutines.all.first { it.id == "week-2-225" }.week)
    assertEquals(480, RunningRoutines.all.first { it.id == "week-6-825" }.runSeconds)
    val finalPreset = RunningRoutines.all.first { it.id == "week-12-2524" }
    assertEquals(1500, finalPreset.runSeconds)
    assertEquals(120, finalPreset.walkSeconds)
    assertEquals(4, finalPreset.loops)
  }

  @Test
  fun stepsPreserveRunWalkIntervalsAndCueOrder() {
    val routine = RunningRoutines.all.first { it.id == "week-1-125" }
    val steps = buildRunningRoutineSteps(routine)

    assertEquals(25, steps.size)
    assertEquals("Brisk walk", steps.first().label)
    assertEquals("Brisk walk", steps[1].label)
    assertEquals(300, (steps[1] as RunningIntervalStep).durationSeconds)
    assertEquals("Easy walk", steps[steps.lastIndex - 2].label)
    assertEquals(300, (steps[steps.lastIndex - 1] as RunningIntervalStep).durationSeconds)
    assertEquals("Run completed", steps.last().label)
    assertEquals(0, steps.first().stageIndex)
    assertEquals(0, steps[1].stageIndex)
    assertEquals(1, steps[2].stageIndex)
    assertEquals(steps[steps.lastIndex - 1].stageIndex, steps.last().stageIndex)
    assertEquals(11, steps.last().stageIndex)
    assertEquals(12, steps.last().stageIndex + 1)
    val intervals = steps.filterIsInstance<RunningIntervalStep>()
    assertEquals(
      listOf(300, 60, 120, 60, 120, 60, 120, 60, 120, 60, 120, 300),
      intervals.map { it.durationSeconds }
    )
    assertTrue(steps.filterIsInstance<RunningCueStep>().any { it.label == "Easy run" && it.loop == 1 })
  }

  @Test
  fun debugModeShortensInitialAndFinalIntervals() {
    val steps = buildRunningRoutineSteps(RunningRoutines.debugRoutine, debugMode = true)
    val intervals = steps.filterIsInstance<RunningIntervalStep>()

    assertEquals(listOf(1, 1, 1, 1, 1, 1), intervals.map { it.durationSeconds })
  }

  @Test
  fun completedRunLogsAreSeparatedByDebugMode() {
    val regularRun = RunningRoutineLog("regular", "week-1-125", "Week 1 · Day 1", 1, false)
    val testRun = RunningRoutineLog("test", "test", "Test", 2, true)
    val logs = listOf(regularRun, testRun)

    assertEquals(listOf(regularRun), completedRunsForMode(logs, debugMode = false))
    assertEquals(listOf(testRun), completedRunsForMode(logs, debugMode = true))
  }
}
