package com.daimun.autoclick

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ll = LinearLayout(this)
        ll.orientation = LinearLayout.VERTICAL
        ll.setPadding(48, 64, 48, 48)

        val title = TextView(this)
        title.text = "Canton AutoClick"
        title.textSize = 22f
        ll.addView(title)

        val info = TextView(this)
        info.textSize = 13f
        info.setPadding(0, 24, 0, 28)
        info.text =
            "Urutan pakai:\n" +
            "1) Izinkan tampil di atas aplikasi lain\n" +
            "2) Aktifkan Accessibility 'Canton AutoClick'\n" +
            "3) Mulai panel mengambang\n\n" +
            "Di panel:\n" +
            "• ➕ Titik = tambah 1 titik klik (tap lokasinya)\n" +
            "• ⏺ Rec = rekam urutan tap (tekan lagi untuk stop)\n" +
            "• ▶ Play / ⏹ Stop, 🔁 loop ulang\n" +
            "• ms = jeda antar klik (mili-detik)\n" +
            "• 🗑 hapus titik, ✕ tutup panel\n\n" +
            "Catatan: saat rekam/tambah titik, layar bertint merah = mode tangkap. " +
            "Panel bisa digeser."
        ll.addView(info)

        ll.addView(btn("1) Izinkan Overlay") {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } else {
                toast("Overlay sudah diizinkan")
            }
        })

        ll.addView(btn("2) Aktifkan Accessibility") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Cari 'Canton AutoClick' lalu aktifkan")
        })

        ll.addView(btn("3) Mulai Panel") {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
                toast("Izinkan overlay dulu (langkah 1)")
                return@btn
            }
            val i = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            toast("Panel dimulai")
        })

        ll.addView(btn("Stop Panel") {
            stopService(Intent(this, OverlayService::class.java))
            toast("Panel dihentikan")
        })

        val sv = ScrollView(this)
        sv.addView(ll)
        setContentView(sv)
    }

    private fun btn(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, 10, 0, 0)
        b.layoutParams = lp
        return b
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
