package com.sahilrajput.pomodoro.ui.main

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingViewModelTest {
  @Test
  fun recordingEntries_areSortedNewestFirst() {
    val entries = listOf(
      recordingEntry(name = "old.m4a", lastModified = 100),
      recordingEntry(name = "new.m4a", lastModified = 300),
      recordingEntry(name = "middle.m4a", lastModified = 200)
    )

    assertEquals(
      listOf("new.m4a", "middle.m4a", "old.m4a"),
      entries.sortedWith(recordingEntryComparator).map(RecordingEntry::name)
    )
  }

  @Test
  fun recordingEntries_keepFoldersBeforeFiles() {
    val entries = listOf(
      recordingEntry(name = "new.m4a", lastModified = 300),
      recordingEntry(name = "folder", isDirectory = true, lastModified = 100)
    )

    assertEquals(
      listOf("folder", "new.m4a"),
      entries.sortedWith(recordingEntryComparator).map(RecordingEntry::name)
    )
  }

  private fun recordingEntry(
    name: String,
    isDirectory: Boolean = false,
    lastModified: Long
  ) = RecordingEntry(
    uri = Uri.EMPTY,
    name = name,
    isDirectory = isDirectory,
    mimeType = null,
    lastModified = lastModified
  )
}
