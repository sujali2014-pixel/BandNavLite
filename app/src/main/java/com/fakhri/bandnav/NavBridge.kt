package com.fakhri.bandnav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

object NavConfig {
    private const val PREF = "bandnav_prefs"

    fun isBlockMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("block_mode", true)

    fun setBlockMode(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean("block_mode", enabled).apply()
    }

    fun getPadCount(ctx: Context): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("pad_count", 2)

    fun setPadCount(ctx: Context, count: Int) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putInt("pad_count", count).apply()
    }
}

object NavNotifier {
    private const val CHANNEL_ID = "bandnav_turn_channel"
    private const val NOTIF_ID = 1010

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Navigasi Band",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Meneruskan arah Google Maps ke Huawei Band"
                enableVibration(true)
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun formatArrow(ctx: Context, dir: String, distLabel: String, street: String): Pair<String, String> {
        if (!NavConfig.isBlockMode(ctx)) {
            val icon = when (dir) {
                "LEFT" -> "⬅️ BELOK KIRI"
                "RIGHT" -> "➡️ BELOK KANAN"
                "UTURN" -> "↩️ PUTAR BALIK"
                "ROUNDABOUT" -> "🔄 BUNDARAN"
                "ARRIVE" -> "🏁 TIBA"
                else -> "⬆️ LURUS"
            }
            val title = if (distLabel.isNotEmpty()) "$icon • $distLabel" else icon
            return title to street.ifBlank { "Ikuti rute" }.take(48)
        }

        // Karakter spasi Braille (\u2800) lebih tahan pemangkasan spasi oleh firmware band
        val sp = "\u2800".repeat(NavConfig.getPadCount(ctx))
        val block = when (dir) {
            "LEFT" -> "${sp}██\n█████\n${sp}██"
            "RIGHT" -> "${sp}██\n█████\n${sp}██" // Bedakan label di judul agar jelas
            "UTURN" -> "████\n█${sp}█\n▼${sp}█"
            "ARRIVE" -> "█▀█▀█\n▀█▀█▀\n█"
            else -> "${sp}▲\n${sp}█\n${sp}█"
        }
        val dirWord = when (dir) {
            "LEFT" -> "KIRI"
            "RIGHT" -> "KANAN"
            "UTURN" -> "PUTAR"
            "ROUNDABOUT" -> "BUNDARAN"
            "ARRIVE" -> "TIBA"
            else -> "LURUS"
        }
        val title = if (distLabel.isNotEmpty()) "$dirWord ($distLabel)" else dirWord
        val body = "$block\n${street.take(32)}".trim()
        return title to body
    }

    fun push(ctx: Context, title: String, body: String) {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID) // Paksa notifikasi baru agar band bergetar ulang
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(body.replace("\n", " "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(false)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    fun pushDoubleVibrateTest(ctx: Context) {
        val (t, b) = formatArrow(ctx, "LEFT", "80 m", "Belok Kiri Sekarang")
        push(ctx, t, b)
        Handler(Looper.getMainLooper()).postDelayed({
            push(ctx, "‼ $t", b)
        }, 1300L)
    }
}

class NavListenerService : NotificationListenerService() {
    private var lastKey = ""
    private var lastSentMs = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.google.android.apps.maps") return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val raw = "$title | $text | $sub".trim()
        if (raw.isBlank()) return

        val dir = detectDirection(raw)
        val distM = parseDistanceMeters(raw)
        val now = System.currentTimeMillis()
        val bucket = when {
            distM < 0 -> -1
            distM <= 50 -> 50
            distM <= 100 -> 100
            distM <= 250 -> 250
            distM <= 500 -> 500
            else -> (distM / 500) * 500
        }

        val key = "$dir:$bucket"
        if (key == lastKey) return
        if (dir == lastKey.substringBefore(":") && now - lastSentMs < 4000L) return

        lastKey = key
        lastSentMs = now

        val distLabel = when {
            distM >= 1000 -> "${"%.1f".format(distM / 1000.0)} km"
            distM > 0 -> "$distM m"
            else -> ""
        }
        val street = text.ifBlank { title }
        val (outTitle, outBody) = NavNotifier.formatArrow(this, dir, distLabel, street)
        NavNotifier.push(this, outTitle, outBody)

        // Getar 2x otomatis saat belokan <= 100 m
        if (distM in 1..100 && dir != "STRAIGHT") {
            Handler(Looper.getMainLooper()).postDelayed({
                NavNotifier.push(this, "‼ $outTitle", outBody)
            }, 1300L)
        }
    }

    private fun detectDirection(s: String): String {
        val l = s.lowercase()
        return when {
            "putar balik" in l || "u-turn" in l -> "UTURN"
            "bundaran" in l || "roundabout" in l -> "ROUNDABOUT"
            "kiri" in l || "left" in l -> "LEFT"
            "kanan" in l || "right" in l -> "RIGHT"
            "tiba" in l || "arrived" in l -> "ARRIVE"
            else -> "STRAIGHT"
        }
    }

    private fun parseDistanceMeters(s: String): Int {
        Regex("""(\d+(?:[.,]\d+)?)\s*km""", RegexOption.IGNORE_CASE).find(s)?.let {
            return (it.groupValues[1].replace(',', '.').toDouble() * 1000).toInt()
        }
        return Regex("""(\d+)\s*m\b""", RegexOption.IGNORE_CASE).find(s)
            ?.groupValues?.get(1)?.toInt() ?: -1
    }
}
