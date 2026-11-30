package com.vitor.avisoteste

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Scheduler {
    const val CHANNEL = "aviso"
    const val CODE_MAIN = 1
    const val CODE_TEST = 2

    fun prefs(c: Context) = c.getSharedPreferences("aviso", Context.MODE_PRIVATE)

    fun canExact(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun nextTrigger(hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun schedule(c: Context, at: Long, msg: String, repeat: Boolean, code: Int) {
        val am = c.getSystemService(AlarmManager::class.java)
        val i = Intent(c, AlarmReceiver::class.java).apply {
            putExtra("msg", msg)
            putExtra("repeat", repeat)
            putExtra("code", code)
        }
        val pi = PendingIntent.getBroadcast(
            c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun notify(c: Context, msg: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        // IMPORTANCE_HIGH = notificação "heads-up": aparece no topo da tela, sobre outros apps
        val ch = NotificationChannel(CHANNEL, "Avisos", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Aviso")
            .setContentText(msg)
            .setStyle(Notification.BigTextStyle().bigText(msg))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(System.currentTimeMillis().toInt(), n)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val msg = i.getStringExtra("msg") ?: "Aviso!"
        val repeat = i.getBooleanExtra("repeat", false)
        val code = i.getIntExtra("code", Scheduler.CODE_MAIN)
        Scheduler.notify(c, msg)
        if (code == Scheduler.CODE_MAIN) {
            val p = Scheduler.prefs(c)
            if (repeat && Scheduler.canExact(c)) {
                val at = Scheduler.nextTrigger(p.getInt("h", 8), p.getInt("m", 0))
                Scheduler.schedule(c, at, msg, true, Scheduler.CODE_MAIN)
            } else {
                p.edit().putBoolean("enabled", false).apply()
            }
        }
    }
}

// Reagenda o aviso depois que o celular reinicia
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        val p = Scheduler.prefs(c)
        if (!p.getBoolean("enabled", false) || !Scheduler.canExact(c)) return
        val at = Scheduler.nextTrigger(p.getInt("h", 8), p.getInt("m", 0))
        Scheduler.schedule(
            c, at, p.getString("msg", "Aviso!") ?: "Aviso!",
            p.getBoolean("repeat", false), Scheduler.CODE_MAIN
        )
    }
}

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val p = Scheduler.prefs(this)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(this).apply {
            text = "Aviso Teste"
            textSize = 24f
        }
        val tp = TimePicker(this).apply {
            setIs24HourView(true)
            hour = p.getInt("h", 8)
            minute = p.getInt("m", 0)
        }
        val et = EditText(this).apply {
            hint = "Mensagem do aviso"
            setText(p.getString("msg", "Hora de testar!"))
        }
        val cb = CheckBox(this).apply {
            text = "Repetir todo dia"
            isChecked = p.getBoolean("repeat", false)
        }
        val status = TextView(this).apply { setPadding(0, pad / 2, 0, 0) }

        val btnSchedule = Button(this).apply { text = "Agendar aviso" }
        val btnTest = Button(this).apply { text = "Testar em 5 segundos" }

        fun guard(): Boolean {
            if (!Scheduler.canExact(this)) {
                Toast.makeText(
                    this, "Permita \"Alarmes e lembretes\" para o app e volte aqui.", Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                )
                return false
            }
            return true
        }

        btnSchedule.setOnClickListener {
            if (!guard()) return@setOnClickListener
            val h = tp.hour
            val m = tp.minute
            val msg = et.text.toString().ifBlank { "Aviso!" }
            val repeat = cb.isChecked
            p.edit().putInt("h", h).putInt("m", m).putString("msg", msg)
                .putBoolean("repeat", repeat).putBoolean("enabled", true).apply()
            val at = Scheduler.nextTrigger(h, m)
            Scheduler.schedule(this, at, msg, repeat, Scheduler.CODE_MAIN)
            status.text = "Agendado para " +
                SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR")).format(Date(at))
        }

        btnTest.setOnClickListener {
            if (!guard()) return@setOnClickListener
            val msg = et.text.toString().ifBlank { "Aviso!" }
            Scheduler.schedule(this, System.currentTimeMillis() + 5000, msg, false, Scheduler.CODE_TEST)
            status.text = "Teste em 5 segundos — saia do app e veja a notificação aparecer."
        }

        root.addView(title)
        root.addView(tp)
        root.addView(et, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(cb)
        root.addView(btnSchedule)
        root.addView(btnTest)
        root.addView(status)

        setContentView(ScrollView(this).apply { addView(root) })
    }
}
