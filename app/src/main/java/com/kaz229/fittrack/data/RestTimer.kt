package com.kaz229.fittrack.data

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
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.kaz229.fittrack.R

/**
 * Un repos entre deux séries : l'heure où il finit et sa durée totale.
 *
 * On garde l'heure de fin plutôt qu'un compteur : le décompte reste juste si l'écran
 * s'éteint, si l'app passe en arrière-plan ou si l'écran se recompose.
 */
data class RestTimer(val endsAtMillis: Long, val totalSeconds: Int) {

    /** Secondes restantes, arrondies au-dessus : « 0:01 » jusqu'au bout, puis « 0:00 ». */
    fun remainingSeconds(nowMillis: Long): Int =
        ((endsAtMillis - nowMillis + 999) / 1000).toInt().coerceAtLeast(0)

    /** Part déjà écoulée, de 0 à 1, pour l'anneau. */
    fun elapsedFraction(nowMillis: Long): Float {
        if (totalSeconds <= 0) return 1f
        val remaining = (endsAtMillis - nowMillis).coerceAtLeast(0) / 1000f
        return (1f - remaining / totalSeconds).coerceIn(0f, 1f)
    }

    fun isOver(nowMillis: Long): Boolean = nowMillis >= endsAtMillis

    /**
     * Ajoute ou retire [deltaSeconds]. Renvoie null si le repos tombe à zéro : retirer
     * plus qu'il ne reste revient à le passer.
     */
    fun adjusted(deltaSeconds: Int, nowMillis: Long): RestTimer? {
        val newEnd = endsAtMillis + deltaSeconds * 1000L
        if (newEnd <= nowMillis) return null
        val remaining = remainingSeconds(nowMillis) + deltaSeconds
        return RestTimer(newEnd, (totalSeconds + deltaSeconds).coerceAtLeast(remaining))
    }

    companion object {
        const val DEFAULT_SECONDS = 90
        const val MIN_SECONDS = 15
        const val MAX_SECONDS = 600
        const val STEP_SECONDS = 15

        fun start(seconds: Int, nowMillis: Long): RestTimer =
            RestTimer(nowMillis + seconds * 1000L, seconds)
    }
}

/**
 * Le signal de fin de repos, téléphone en poche ou écran éteint.
 *
 * Pendant le repos, une notification discrète affiche le décompte. À l'heure dite,
 * une alarme réveille l'app : le téléphone vibre et la notification annonce la
 * série suivante. C'est le seul endroit qui vibre, pour ne jamais vibrer deux fois.
 */
object RestAlarm {

    private const val CHANNEL_ID = "repos"
    private const val NOTIFICATION_ID = 4_200
    private const val REQUEST_CODE = 4_200

    fun schedule(context: Context, timer: RestTimer) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context)
        // L'app n'est pas sur le Play Store : USE_EXACT_ALARM est accordée d'office.
        // Si un jour elle ne l'est plus, l'alarme part quand même, un peu moins précise.
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAtMillis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAtMillis, pending)
        }
        showCountdown(context, timer)
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, RestAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openApp(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            ?.let {
                PendingIntent.getActivity(context, REQUEST_CODE, it, PendingIntent.FLAG_IMMUTABLE)
            }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun createChannel(context: Context) {
        // Silencieux : le décompte ne doit pas sonner, et la vibration de fin est
        // déclenchée à la main pour vibrer même quand les notifications sont coupées.
        val channel = NotificationChannel(CHANNEL_ID, "Repos", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Décompte du repos entre deux séries" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun showCountdown(context: Context, timer: RestTimer) {
        if (!canNotify(context)) return
        createChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Repos")
            .setContentText("Prochaine série à la fin du décompte")
            .setWhen(timer.endsAtMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .apply { openApp(context)?.let(::setContentIntent) }
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    /** Appelé par l'alarme : vibre, et remplace le décompte par l'annonce de la série. */
    fun ring(context: Context) {
        vibrate(context)
        if (!canNotify(context)) return
        createChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Repos terminé")
            .setContentText("À la série suivante.")
            .setAutoCancel(true)
            .setSilent(true)
            // Une annonce périmée n'a rien à faire dans le volet
            .setTimeoutAfter(60_000)
            .apply { openApp(context)?.let(::setContentIntent) }
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    private fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        // Trois impulsions : assez pour se sentir dans une poche, pas assez pour agacer
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350, 150, 350), -1)
        // Sans l'usage « alarme », Android ignore la vibration d'une app en arrière-plan :
        // or c'est justement le cas du téléphone posé, écran éteint.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
    }
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = RestAlarm.ring(context)
}
