package com.sahilrajput.pomodoro.ui.main

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Test

class RunningRoutinesTest {
  @Test
  fun presets_includeTestAndAllSixWeeks() {
    assertEquals(19, RunningRoutines.all.size)
    assertEquals(19, RunningRoutines.all.map { it.id }.distinct().size)
    val testRoutine = RunningRoutines.all.first { it.id == "test" }
    assertEquals("Test", testRoutine.displayName)
    assertEquals(1, testRoutine.runSeconds)
    assertEquals(1, testRoutine.walkSeconds)
    assertEquals(2, testRoutine.loops)
    assertEquals("Week 2 (current)", RunningRoutines.all.first { it.id == "week-2-225" }.week)
    assertEquals(480, RunningRoutines.all.first { it.id == "week-6-825" }.runSeconds)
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
    val intervals = steps.filterIsInstance<RunningIntervalStep>()
    assertEquals(
      listOf(300, 60, 120, 60, 120, 60, 120, 60, 120, 60, 120, 300),
      intervals.map { it.durationSeconds }
    )
    assertTrue(steps.filterIsInstance<RunningCueStep>().any { it.label == "Easy run" && it.loop == 1 })
  }
}
