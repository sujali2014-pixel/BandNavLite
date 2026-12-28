package com.fakhri.bandnav

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val header = TextView(this).apply {
            text = "BandNav Lite — Huawei Band 10"
            textSize = 20f
        }

        val btnPostPerm = Button(this).apply {
            text = "1. Izinkan Notifikasi (Android 13+)"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
                } else {
                    Toast.makeText(context, "Sudah aktif di Android ini", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnListener = Button(this).apply {
            text = "2. Aktifkan Akses Notifikasi"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val switchBlock = Switch(this).apply {
            text = "Mode Panah Blok (OFF = Emoji + Teks)"
            isChecked = NavConfig.isBlockMode(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                NavConfig.setBlockMode(this@MainActivity, checked)
            }
        }

        val preview = TextView(this).apply {
            textSize = 15f
            setPadding(0, 24, 0, 24)
        }

        fun refreshPreview() {
            val (t, b) = NavNotifier.formatArrow(this, "LEFT", "150 m", "Jl. Pahlawan")
            preview.text = "Pratinjau Layar Band (Spasi=${NavConfig.getPadCount(this)}):\n$t\n$b"
        }

        val seekPad = SeekBar(this).apply {
            max = 8
            progress = NavConfig.getPadCount(this@MainActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    NavConfig.setPadCount(this@MainActivity, p)
                    refreshPreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val btnTestPush = Button(this).apply {
            text = "Tes Kirim Panah ke Band"
            setOnClickListener {
                val (t, b) = NavNotifier.formatArrow(this@MainActivity, "LEFT", "150 m", "Jl. Pahlawan")
                NavNotifier.push(this@MainActivity, t, b)
            }
        }

        val btnTestVibe = Button(this).apply {
            text = "Tes Getar 2x (Belokan Dekat)"
            setOnClickListener {
                NavNotifier.pushDoubleVibrateTest(this@MainActivity)
            }
        }

        listOf(header, btnPostPerm, btnListener, switchBlock, seekPad, preview, btnTestPush, btnTestVibe)
            .forEach { root.addView(it) }

        setContentView(ScrollView(this).apply { addView(root) })
        refreshPreview()
    }
}
