package com.sahilrajput.pomodoro.ui.main

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sahilrajput.pomodoro.MainActivity
import java.util.Calendar

internal object TimeblockAlarms {
  const val ACTION_START = "com.sahilrajput.pomodoro.timeblocks.START"
  const val ACTION_FINISH = "com.sahilrajput.pomodoro.timeblocks.FINISH"
  const val ACTION_STATE_CHANGED = "com.sahilrajput.pomodoro.timeblocks.STATE_CHANGED"
  const val ACTION_STOP_ALARM_SOUND = "com.sahilrajput.pomodoro.timeblocks.STOP_ALARM_SOUND"
  const val ACTION_RESTORE = "android.intent.action.BOOT_COMPLETED"

  fun canScheduleExact(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
      (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

  fun scheduleStart(context: Context, timer: Timeblock, exact: Boolean) {
    val scheduledAt = timer.scheduledAtMillis ?: return
    schedule(context, timer.id, ACTION_START, scheduledAt, exact)
  }

  fun scheduleFinish(context: Context, timer: Timeblock, exact: Boolean) {
    val endsAt = timer.endsAtMillis ?: return
    schedule(context, timer.id, ACTION_FINISH, endsAt, exact)
  }

  fun cancel(context: Context, timerId: String) {
    cancel(context, timerId, ACTION_START)
    cancel(context, timerId, ACTION_FINISH)
  }

  fun cancelFinish(context: Context, timerId: String) {
    cancel(context, timerId, ACTION_FINISH)
  }

  fun stopAlarmSound(context: Context, timerId: String? = null) {
    val intent = Intent(context, TimeblockAlarmReceiver::class.java)
      .setAction(ACTION_STOP_ALARM_SOUND)
    if (timerId != null) intent.putExtra(EXTRA_TIMER_ID, timerId)
    context.sendBroadcast(intent)
  }

  private fun schedule(context: Context, timerId: String, action: String, atMillis: Long, exact: Boolean) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = alarmIntent(context, timerId, action)
    val pendingIntent = PendingIntent.getBroadcast(
      context,
      timerId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    if (exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
      throw SecurityException("Exact alarm access is not enabled")
    }
    if (exact) {
      alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
    } else {
      alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent)
    }
  }

  private fun cancel(context: Context, timerId: String, action: String) {
    val intent = alarmIntent(context, timerId, action)
    val pendingIntent = PendingIntent.getBroadcast(
      context,
      timerId.hashCode(),
      intent,
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    ) ?: return
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pendingIntent)
    pendingIntent.cancel()
  }

  private fun alarmIntent(context: Context, timerId: String, action: String) =
    Intent(context, TimeblockAlarmReceiver::class.java)
      .setAction(action)
      .setData(Uri.parse("pomodoro-timeblocks://$action/$timerId"))
      .putExtra(EXTRA_TIMER_ID, timerId)

  const val EXTRA_TIMER_ID = "timeblock_id"
}

class TimeblockAlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val pendingResult = goAsync()
    Thread {
      try {
        when (intent.action) {
          TimeblockAlarms.ACTION_RESTORE -> restoreAlarms(context)
          TimeblockAlarms.ACTION_START -> startScheduledTimer(context, intent.getStringExtra(TimeblockAlarms.EXTRA_TIMER_ID))
          TimeblockAlarms.ACTION_FINISH -> finishTimer(context, intent.getStringExtra(TimeblockAlarms.EXTRA_TIMER_ID))
          TimeblockAlarms.ACTION_STOP_ALARM_SOUND ->
            stopAlarmSound(context, intent.getStringExtra(TimeblockAlarms.EXTRA_TIMER_ID))
        }
      } catch (error: Exception) {
        Log.e(TAG, "Could not process Timeblocks alarm", error)
      } finally {
        pendingResult.finish()
      }
    }.start()
  }

  private fun restoreAlarms(context: Context) {
    val treeUri = savedTreeUri(context) ?: return
    val data = TimeblockStorage(context).load(treeUri)
    val exact = TimeblockAlarms.canScheduleExact(context)
    data.timers.forEach { timer ->
      if (timer.scheduledAtMillis != null) TimeblockAlarms.scheduleStart(context, timer, exact)
      if (timer.endsAtMillis != null) TimeblockAlarms.scheduleFinish(context, timer, exact)
    }
  }

  private fun startScheduledTimer(context: Context, timerId: String?) {
    val id = timerId ?: return
    val treeUri = savedTreeUri(context) ?: return
    val storage = TimeblockStorage(context)
    val data = storage.load(treeUri)
    val timer = data.timers.firstOrNull { it.id == id } ?: return
    val scheduledAt = timer.scheduledAtMillis ?: return
    val now = System.currentTimeMillis()
    if (scheduledAt > now) {
      TimeblockAlarms.scheduleStart(context, timer, TimeblockAlarms.canScheduleExact(context))
      return
    }
    val nextScheduledAt = timer.scheduleDays?.let { days ->
      nextScheduledOccurrence(scheduledAt, days)
    }
    val running = timer.copy(
      scheduledAtMillis = nextScheduledAt,
      remainingSeconds = timer.durationSeconds,
      endsAtMillis = now + timer.durationSeconds * 1000L
    )
    storage.save(treeUri, data.copy(timers = data.timers.replace(running)))
    TimeblockAlarms.scheduleFinish(context, running, TimeblockAlarms.canScheduleExact(context))
    if (nextScheduledAt != null) {
      TimeblockAlarms.scheduleStart(context, running, TimeblockAlarms.canScheduleExact(context))
    }
    notifyStateChanged(context)
    postTimeblockNotification(context, "Timer started", running.name, "schedule", running.id.hashCode())
  }

  private fun nextScheduledOccurrence(fromMillis: Long, scheduleDays: Set<Int>): Long {
    val isDaily = scheduleDays.isEmpty()
    val calendar = Calendar.getInstance().apply { timeInMillis = fromMillis }
    for (offset in 1..8) {
      val candidate = Calendar.getInstance().apply {
        timeInMillis = fromMillis
        add(Calendar.DAY_OF_YEAR, offset)
      }
      if (isDaily || candidate.get(Calendar.DAY_OF_WEEK) in scheduleDays) {
        return candidate.timeInMillis
      }
    }
    return calendar.timeInMillis
  }

  private fun finishTimer(context: Context, timerId: String?) {
    val id = timerId ?: return
    val treeUri = savedTreeUri(context) ?: return
    val storage = TimeblockStorage(context)
    val data = storage.load(treeUri)
    val timer = data.timers.firstOrNull { it.id == id } ?: return
    val endsAt = timer.endsAtMillis ?: return
    val now = System.currentTimeMillis()
    if (endsAt > now) {
      TimeblockAlarms.scheduleFinish(context, timer, TimeblockAlarms.canScheduleExact(context))
      return
    }
    val next = if (timer.repeat) {
      val durationMillis = timer.durationSeconds * 1000L
      val elapsedCycles = ((now - endsAt) / durationMillis) + 1
      timer.copy(endsAtMillis = endsAt + elapsedCycles * durationMillis)
    } else {
      timer.copy(remainingSeconds = 0, endsAtMillis = null)
    }
    storage.save(treeUri, data.copy(timers = data.timers.replace(next)))
    notifyStateChanged(context)
    TimeblockAlarmSoundService.start(context, timer.id, timer.name)
    if (next.endsAtMillis != null) {
      TimeblockAlarms.scheduleFinish(context, next, TimeblockAlarms.canScheduleExact(context))
    }
  }

  private fun savedTreeUri(context: Context): Uri? =
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
      .getString(KEY_STORAGE_URI, null)
      ?.let(Uri::parse)

  private fun stopAlarmSound(context: Context, timerId: String?) {
    val timerIds = timerId?.let(::setOf) ?: TimeblockAlarmSoundService.activeTimerIds(context)
    if (timerIds.isEmpty()) {
      TimeblockAlarmSoundService.stop(context)
      return
    }
    try {
      val treeUri = savedTreeUri(context) ?: return
      val storage = TimeblockStorage(context)
      val data = storage.load(treeUri)
      val updatedTimers = data.timers.map { timer ->
        if (timer.id in timerIds) {
          timer.copy(remainingSeconds = 0, endsAtMillis = null)
        } else {
          timer
        }
      }
      if (updatedTimers != data.timers) {
        storage.save(treeUri, data.copy(timers = updatedTimers))
        notifyStateChanged(context)
      }
    } finally {
      timerIds.forEach { TimeblockAlarms.cancelFinish(context, it) }
      if (timerId == null) TimeblockAlarmSoundService.stop(context)
      else TimeblockAlarmSoundService.stopTimer(context, timerId)
    }
  }

  private fun notifyStateChanged(context: Context) {
    context.sendBroadcast(
      Intent(TimeblockAlarms.ACTION_STATE_CHANGED).setPackage(context.packageName)
    )
  }

  private fun postTimeblockNotification(
    context: Context,
    title: String,
    message: String,
    soundKey: String,
    notificationId: Int
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      Log.w(TAG, "Notification permission is not granted; skipping Timeblocks notification")
      return
    }
    val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    val soundUri = preferences.getString("${soundKey}_sound_uri", null)?.let(Uri::parse)
    val channelId = "$soundKey-${Integer.toHexString(soundUri?.toString()?.hashCode() ?: 0)}"
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        channelId,
        if (soundKey == "schedule") "Scheduled timer alerts" else "Timer completion alerts",
        NotificationManager.IMPORTANCE_HIGH
      ).apply {
        description = if (soundKey == "schedule") "Alerts when a scheduled timer starts" else "Alerts when a timer finishes"
        setSound(
          soundUri ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM),
          AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        )
      }
      notificationManager.createNotificationChannel(channel)
    }
    val openApp = PendingIntent.getActivity(
      context,
      notificationId,
      Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TIMEBLOCKS)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val builder = NotificationCompat.Builder(context, channelId)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle(title)
      .setContentText(message)
      .setContentIntent(openApp)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      builder.setSound(soundUri ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM))
    }
    try {
      NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    } catch (error: SecurityException) {
      Log.w(TAG, "Could not post Timeblocks notification", error)
    }
  }

  private fun List<Timeblock>.replace(updated: Timeblock): List<Timeblock> =
    map { if (it.id == updated.id) updated else it }

  private companion object {
    const val TAG = "TimeblockAlarm"
    const val PREFERENCES = "pomodoro_settings"
    const val KEY_STORAGE_URI = "timeblocks_storage_uri"
  }
}
