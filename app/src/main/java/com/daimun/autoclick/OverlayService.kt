package com.daimun.autoclick

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var panel: View? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var captureView: View? = null

    // titik: x, y, delayMs (delay dipakai saat hasil rekam; 0 = pakai interval)
    private val points = ArrayList<Triple<Float, Float, Long>>()
    private var recording = false
    private var playing = false
    private var lastRecordTime = 0L
    private var intervalMs = 1000L
    private var loop = true
    private var playThread: Thread? = null

    private val main = Handler(Looper.getMainLooper())
    private lateinit var statusTv: TextView
    private lateinit var loopBtn: Button

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForeground(1, buildNotification())
        showPanel()
    }

    private fun buildNotification(): Notification {
        val chId = "autoclick"
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(chId, "AutoClick", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, chId) else Notification.Builder(this)
        return builder
            .setContentTitle("Canton AutoClick aktif")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun showPanel() {
        val ll = LinearLayout(this)
        ll.orientation = LinearLayout.VERTICAL
        ll.setBackgroundColor(Color.parseColor("#E61A1A2E"))
        ll.setPadding(14, 14, 14, 14)

        statusTv = TextView(this)
        statusTv.setTextColor(Color.WHITE)
        statusTv.textSize = 11f
        ll.addView(statusTv)

        val row1 = LinearLayout(this)
        row1.addView(mkBtn("➕ Titik") { startCapture() })
        row1.addView(mkBtn("⏺ Rec") { toggleRecord() })
        row1.addView(mkBtn("🗑") { points.clear(); updateStatus(); toast("Titik dihapus") })
        ll.addView(row1)

        val row2 = LinearLayout(this)
        row2.addView(mkBtn("▶ Play") { startPlay() })
        row2.addView(mkBtn("⏹ Stop") { stopPlay() })
        loopBtn = mkBtn("🔁 ON") { loop = !loop; loopBtn.text = if (loop) "🔁 ON" else "🔁 OFF" }
        row2.addView(loopBtn)
        ll.addView(row2)

        val row3 = LinearLayout(this)
        val lbl = TextView(this)
        lbl.text = "ms:"
        lbl.setTextColor(Color.WHITE)
        lbl.textSize = 11f
        val intervalEt = EditText(this)
        intervalEt.setText("1000")
        intervalEt.inputType = InputType.TYPE_CLASS_NUMBER
        intervalEt.setTextColor(Color.WHITE)
        intervalEt.textSize = 11f
        intervalEt.minimumWidth = 160
        row3.addView(lbl)
        row3.addView(intervalEt)
        row3.addView(mkBtn("set") {
            intervalMs = intervalEt.text.toString().toLongOrNull()?.coerceAtLeast(10L) ?: 1000L
            updateStatus()
            toast("Interval ${intervalMs}ms")
        })
        row3.addView(mkBtn("✕") { stopSelf() })
        ll.addView(row3)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = 0
        lp.y = 220
        makeDraggable(ll, lp)

        panel = ll
        panelLp = lp
        wm.addView(ll, lp)
        updateStatus()
    }

    private fun mkBtn(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.textSize = 10f
        b.isAllCaps = false
        b.setPadding(10, 6, 10, 6)
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(3, 3, 3, 3)
        b.layoutParams = lp
        return b
    }

    private fun makeDraggable(view: View, lp: WindowManager.LayoutParams) {
        var ix = 0
        var iy = 0
        var tx = 0f
        var ty = 0f
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    ix = lp.x; iy = lp.y; tx = e.rawX; ty = e.rawY; false
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = ix + (e.rawX - tx).toInt()
                    lp.y = iy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(view, lp); true
                }
                else -> false
            }
        }
    }

    private fun updateStatus() {
        val rec = if (recording) " | REC" else ""
        statusTv.text = "Titik: ${points.size} | ${intervalMs}ms$rec"
    }

    // ---- tambah 1 titik ----
    private fun startCapture() {
        if (recording) { toast("Stop rekam dulu"); return }
        addCaptureOverlay { x, y ->
            points.add(Triple(x, y, 0L))
            removeCapture()
            bringPanelToFront()
            updateStatus()
            toast("Titik #${points.size}: ${x.toInt()},${y.toInt()}")
        }
        bringPanelToFront()
    }

    // ---- rekam urutan tap ----
    private fun toggleRecord() {
        if (!recording) {
            recording = true
            lastRecordTime = 0L
            updateStatus()
            addCaptureOverlay { x, y ->
                val now = SystemClock.uptimeMillis()
                val delay = if (lastRecordTime == 0L) 0L else (now - lastRecordTime)
                lastRecordTime = now
                points.add(Triple(x, y, delay))
                updateStatus()
                toast("Rec #${points.size}")
            }
            bringPanelToFront()
            toast("Rekam: tap titik berurutan. Tekan Rec lagi untuk stop.")
        } else {
            recording = false
            removeCapture()
            bringPanelToFront()
            updateStatus()
            toast("Stop rekam. ${points.size} titik.")
        }
    }

    private fun addCaptureOverlay(onTap: (Float, Float) -> Unit) {
        if (captureView != null) return
        val v = View(this)
        v.setBackgroundColor(Color.parseColor("#22FF3B30"))
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) onTap(e.rawX, e.rawY)
            true
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        captureView = v
        wm.addView(v, lp)
    }

    private fun removeCapture() {
        captureView?.let { runCatching { wm.removeView(it) } }
        captureView = null
    }

    private fun bringPanelToFront() {
        val p = panel ?: return
        val lp = panelLp ?: return
        runCatching { wm.removeView(p) }
        runCatching { wm.addView(p, lp) }
    }

    // ---- playback ----
    private fun startPlay() {
        if (playing) return
        if (recording) { toast("Stop rekam dulu"); return }
        if (points.isEmpty()) { toast("Belum ada titik"); return }
        if (ClickService.instance == null) { toast("Aktifkan Accessibility dulu"); return }
        playing = true
        updateStatus()
        val snapshot = ArrayList(points)
        playThread = Thread {
            try {
                do {
                    for (p in snapshot) {
                        if (!playing) break
                        main.post { ClickService.instance?.tap(p.first, p.second) }
                        val wait = if (p.third > 0L) p.third else intervalMs
                        Thread.sleep(wait)
                    }
                } while (playing && loop)
            } catch (_: InterruptedException) {
            }
            playing = false
            main.post { updateStatus() }
        }
        playThread?.start()
        toast("Play (${snapshot.size} titik)")
    }

    private fun stopPlay() {
        if (!playing) return
        playing = false
        playThread?.interrupt()
        playThread = null
        updateStatus()
        toast("Stop")
    }

    private fun toast(s: String) {
        main.post { Toast.makeText(applicationContext, s, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        stopPlay()
        removeCapture()
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        super.onDestroy()
    }
}
