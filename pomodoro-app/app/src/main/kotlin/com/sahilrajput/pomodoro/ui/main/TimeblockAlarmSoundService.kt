package com.sahilrajput.pomodoro.ui.main

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sahilrajput.pomodoro.MainActivity

class TimeblockAlarmSoundService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var mediaPlayer: MediaPlayer? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var alarmActive = false
  private val activeTimerNames = linkedMapOf<String, String>()
  private var timerName = "Timer finished"

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_REMOVE_TIMER -> {
        removeTimer(intent.getStringExtra(EXTRA_TIMER_ID))
        return START_NOT_STICKY
      }
      ACTION_START -> {
        val timerId = intent.getStringExtra(EXTRA_TIMER_ID)
        if (timerId.isNullOrBlank()) {
          stopSelf()
          return START_NOT_STICKY
        }
        timerName = intent.getStringExtra(EXTRA_TIMER_NAME)?.takeIf(String::isNotBlank) ?: "Timer finished"
        activeTimerNames[timerId] = timerName
        updateAlarmState()
        if (!alarmActive) startAlarm() else updateForegroundNotification()
      }
      else -> stopSelf()
    }
    return START_NOT_STICKY
  }

  private fun removeTimer(timerId: String?) {
    val dismissedTimerIds = timerId
      ?.takeIf { activeTimerNames.remove(it) != null }
      ?.let(::listOf)
      .orEmpty()
    updateAlarmState(dismissedTimerIds)
    if (activeTimerNames.isEmpty()) {
      stopSelf()
    } else {
      timerName = activeTimerNames.values.last()
      updateForegroundNotification()
    }
  }

  private fun startAlarm() {
    alarmActive = true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        buildNotification(),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      )
    } else {
      startForeground(NOTIFICATION_ID, buildNotification())
    }
    wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
      .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:TimeblockAlarm")
      .apply {
        setReferenceCounted(false)
        acquire()
      }
    playSound()
  }

  private fun playSound() {
    if (!alarmActive) return
    val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    val soundUri = preferences.getString(KEY_TIMER_SOUND_URI, null)?.let(Uri::parse)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    if (soundUri == null) {
      Log.e(TAG, "No default timer alarm sound is available")
      stopSelf()
      return
    }
    val player = MediaPlayer()
    mediaPlayer = player
    player.setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    )
    player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
    player.setOnPreparedListener { prepared ->
      if (alarmActive && mediaPlayer === prepared) prepared.start()
    }
    player.setOnCompletionListener { completed ->
      if (mediaPlayer === completed) {
        mediaPlayer = null
        completed.release()
        val pauseSeconds = preferences.getInt(KEY_ALARM_PAUSE_SECONDS, DEFAULT_ALARM_PAUSE_SECONDS)
        handler.postDelayed(::playSound, pauseSeconds * 1000L)
      }
    }
    player.setOnErrorListener { failed, what, extra ->
      if (mediaPlayer === failed) {
        mediaPlayer = null
        failed.release()
        Log.e(TAG, "Could not play timer alarm sound (what=$what, extra=$extra)")
        stopSelf()
      }
      true
    }
    try {
      player.setDataSource(this, soundUri)
      player.prepareAsync()
    } catch (error: java.io.IOException) {
      failPlayback(player, error)
    } catch (error: SecurityException) {
      failPlayback(player, error)
    } catch (error: IllegalArgumentException) {
      failPlayback(player, error)
    } catch (error: IllegalStateException) {
      failPlayback(player, error)
    }
  }

  private fun failPlayback(player: MediaPlayer, error: Exception) {
    if (mediaPlayer === player) {
      mediaPlayer = null
      player.release()
      Log.e(TAG, "Could not play timer alarm sound", error)
      stopSelf()
    }
  }

  private fun buildNotification() =
    NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle(timerName)
      .setContentText("Repeating alarm sound")
      .setContentIntent(
        PendingIntent.getActivity(
          this,
          NOTIFICATION_ID,
          Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TIMEBLOCKS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
      )
      .addAction(
        android.R.drawable.ic_media_pause,
        "Stop sound",
        PendingIntent.getBroadcast(
          this,
          STOP_REQUEST_CODE,
          Intent(this, TimeblockAlarmReceiver::class.java)
            .setAction(TimeblockAlarms.ACTION_STOP_ALARM_SOUND)
            .setPackage(packageName),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
      )
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setOnlyAlertOnce(true)
      .setOngoing(true)
      .setSilent(true)
      .build()

  private fun updateForegroundNotification() {
    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceCompat.startForeground(
        this,
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun updateAlarmState(dismissedTimerIds: List<String> = emptyList()) {
    getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
      .edit()
      .putStringSet(KEY_ACTIVE_TIMER_IDS, activeTimerNames.keys.toSet())
      .apply()
    val intent = Intent(ACTION_STATE_CHANGED)
        .setPackage(packageName)
        .putStringArrayListExtra(EXTRA_ACTIVE_TIMER_IDS, ArrayList(activeTimerNames.keys))
    if (dismissedTimerIds.isNotEmpty()) {
      intent.putStringArrayListExtra(EXTRA_DISMISSED_TIMER_IDS, ArrayList(dismissedTimerIds))
    }
    sendBroadcast(intent)
  }

  override fun onDestroy() {
    alarmActive = false
    handler.removeCallbacksAndMessages(null)
    mediaPlayer?.release()
    mediaPlayer = null
    wakeLock?.let { if (it.isHeld) it.release() }
    wakeLock = null
    val dismissedTimerIds = activeTimerNames.keys.toList()
    activeTimerNames.clear()
    updateAlarmState(dismissedTimerIds)
    stopForeground(STOP_FOREGROUND_REMOVE)
    getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        "Repeating timer alarms",
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = "Repeating sound for completed Timeblocks timers"
        setSound(null, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
      }
      getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
  }

  companion object {
    const val ACTION_STATE_CHANGED = "com.sahilrajput.pomodoro.timeblocks.ALARM_SOUND_STATE_CHANGED"
    const val EXTRA_ACTIVE_TIMER_IDS = "active_timer_ids"
    const val EXTRA_DISMISSED_TIMER_IDS = "dismissed_timer_ids"
    private const val ACTION_START = "com.sahilrajput.pomodoro.timeblocks.ALARM_SOUND_START"
    private const val ACTION_REMOVE_TIMER = "com.sahilrajput.pomodoro.timeblocks.ALARM_SOUND_REMOVE_TIMER"
    private const val EXTRA_TIMER_NAME = "timer_name"
    private const val EXTRA_TIMER_ID = "timer_id"
    private const val CHANNEL_ID = "timeblock_repeating_alarm"
    private const val NOTIFICATION_ID = 1003
    private const val STOP_REQUEST_CODE = 1004
    private const val PREFERENCES = "pomodoro_settings"
    private const val KEY_TIMER_SOUND_URI = "timer_sound_uri"
    private const val KEY_ALARM_PAUSE_SECONDS = "timeblocks_alarm_pause_seconds"
    private const val KEY_ACTIVE_TIMER_IDS = "timeblocks_alarm_sound_timer_ids"
    private const val DEFAULT_ALARM_PAUSE_SECONDS = 7
    private const val TAG = "TimeblockAlarmSound"

    fun start(context: Context, timerId: String, timerName: String) {
      val intent = Intent(context, TimeblockAlarmSoundService::class.java)
        .setAction(ACTION_START)
        .putExtra(EXTRA_TIMER_ID, timerId)
        .putExtra(EXTRA_TIMER_NAME, timerName)
      ContextCompat.startForegroundService(context, intent)
    }

    fun stopTimer(context: Context, timerId: String) {
      if (timerId !in activeTimerIds(context)) return
      context.startService(
        Intent(context, TimeblockAlarmSoundService::class.java)
          .setAction(ACTION_REMOVE_TIMER)
          .putExtra(EXTRA_TIMER_ID, timerId)
      )
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, TimeblockAlarmSoundService::class.java))
    }

    fun activeTimerIds(context: Context): Set<String> =
      context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getStringSet(KEY_ACTIVE_TIMER_IDS, emptySet())
        ?.toSet()
        .orEmpty()
  }
}
