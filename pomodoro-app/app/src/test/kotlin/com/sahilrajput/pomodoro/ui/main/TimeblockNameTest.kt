package com.sahilrajput.pomodoro.ui.main

import java.util.Locale
import java.util.TimeZone
import junit.framework.TestCase.assertEquals
import org.junit.Test

class TimeblockNameTest {
  @Test
  fun defaultName_usesDateAndAddsIncrementingSuffixForDuplicateMinutes() {
    val originalLocale = Locale.getDefault()
    val originalTimeZone = TimeZone.getDefault()
    try {
      Locale.setDefault(Locale.US)
      TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
      val instant = 1_796_919_600_000L

      assertEquals("4:20 pm, 10 Dec 2026", defaultTimeblockName(emptyList(), instant))
      assertEquals("4:20 pm, 10 Dec 2026 (1)", defaultTimeblockName(listOf("4:20 pm, 10 Dec 2026"), instant))
      assertEquals(
        "4:20 pm, 10 Dec 2026 (2)",
        defaultTimeblockName(listOf("4:20 pm, 10 Dec 2026", "4:20 pm, 10 Dec 2026 (1)"), instant)
      )
    } finally {
      Locale.setDefault(originalLocale)
      TimeZone.setDefault(originalTimeZone)
    }
  }
}
