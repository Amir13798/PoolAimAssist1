package com.amir.poolaimassist

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.*

class OverlayService : Service() {
    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var guide: OverlayView? = null
    private var wm: WindowManager? = null
    private var panel: LinearLayout? = null
    private var panelBody: LinearLayout? = null
    private var guidanceText: TextView? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(7, notification())
        val code = i?.getIntExtra("code", -1) ?: -1
        @Suppress("DEPRECATION")
        val data = i?.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY
        projection = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
            .getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, handler)

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        guide = OverlayView(this)
        wm!!.addView(guide, WindowManager.LayoutParams(
            -1, -1, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ))
        createPanel(type)

        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        vd = projection?.createVirtualDisplay(
            "PoolGuide", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, handler
        )
        handler.post(object : Runnable {
            override fun run() {
                process()
                handler.postDelayed(this, 500)
            }
        })
        return START_NOT_STICKY
    }

    private fun createPanel(type: Int) {
        val dark = Color.rgb(24, 28, 38)
        panelBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 4, 10, 8)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 6, 6, 6)
            setBackgroundColor(Color.rgb(13, 105, 150))
        }
        header.addView(TextView(this).apply {
            text = "POOL AIM  •  پنل ابزار"
            setTextColor(Color.WHITE)
            textSize = 13f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            text = "−"
            setOnClickListener {
                val body = panelBody
                body?.visibility = if (body?.visibility == View.GONE) View.VISIBLE else View.GONE
            }
        })
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(dark)
            addView(header)
            addView(panelBody)
        }
        fun tool(label: String, initial: Boolean, change: (Boolean) -> Unit) {
            var enabled = initial
            panelBody!!.addView(Button(this).apply {
                text = "✓  $label"
                isAllCaps = false
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.rgb(45, 54, 68))
                setOnClickListener {
                    enabled = !enabled
                    text = (if (enabled) "✓  " else "○  ") + label
                    change(enabled)
                    guide?.invalidate()
                }
            }, LinearLayout.LayoutParams(-1, 42).apply { bottomMargin = 3 })
        }
        panelBody!!.addView(TextView(this).apply {
            text = "ابزارهای روی میز"
            setTextColor(Color.LTGRAY)
            textSize = 12f
            setPadding(4, 5, 4, 4)
        })
        tool("ایم اسیست / خط نشانه", true) { guide?.showAim = it }
        tool("مسیر توپ هدف", true) { guide?.showObjectPath = it }
        tool("مسیر توپ سفید بعد از ضربه", true) { guide?.showCueAfter = it }
        tool("ادامه خط نشانه تا جلوتر", true) { guide?.showExtendedAim = it }
        tool("نمایش توپ‌ها و جیب‌ها", true) { guide?.showBalls = it }
        tool("راهنمای ضربه بانکی", true) { guide?.showBank = it }
        val routeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        routeRow.addView(Button(this).apply {
            text = "مسیر قبلی"
            isAllCaps = false
            setOnClickListener {
                val g = guide ?: return@setOnClickListener
                if (g.plans.isNotEmpty()) {
                    g.selectedPlanIndex = (g.selectedPlanIndex - 1).coerceAtLeast(0)
                    guidanceText?.text = "مسیر انتخابی: ${g.selectedPlanIndex + 1} از ${g.plans.size}"
                    g.invalidate()
                }
            }
        }, LinearLayout.LayoutParams(0, 42, 1f))
        routeRow.addView(Button(this).apply {
            text = "مسیر بعدی"
            isAllCaps = false
            setOnClickListener {
                val g = guide ?: return@setOnClickListener
                if (g.plans.isNotEmpty()) {
                    g.selectedPlanIndex = (g.selectedPlanIndex + 1).coerceAtMost(g.plans.lastIndex)
                    guidanceText?.text = "مسیر انتخابی: ${g.selectedPlanIndex + 1} از ${g.plans.size}"
                    g.invalidate()
                }
            }
        }, LinearLayout.LayoutParams(0, 42, 1f))
        panelBody!!.addView(routeRow)
        panelBody!!.addView(Button(this).apply {
            text = "ضخامت خطوط: تغییر"
            isAllCaps = false
            setOnClickListener {
                val g = guide ?: return@setOnClickListener
                g.lineThickness = when {
                    g.lineThickness < 4f -> 5f
                    g.lineThickness < 6f -> 7f
                    else -> 3f
                }
                g.invalidate()
                text = "ضخامت خطوط: ${g.lineThickness.toInt()}"
            }
        }, LinearLayout.LayoutParams(-1, 40).apply { bottomMargin = 3 })
        guidanceText = TextView(this).apply {
            text = "در انتظار تشخیص میز و توپ‌ها..."
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding(5, 7, 5, 7)
        }
        panelBody!!.addView(guidanceText)
        panelBody!!.addView(TextView(this).apply {
            text = "سه خط: سفید تا برخورد، توپ هدف تا پاکت، و مسیر تقریبی سفید پس از برخورد. قدرت و چرخش خودکار خوانده نمی‌شود؛ مقصد سفید تخمینی است."
            setTextColor(Color.LTGRAY)
            textSize = 10f
            setPadding(4, 6, 4, 5)
        })
        panelBody!!.addView(Button(this).apply {
            text = "بستن پنل و توقف راهنما"
            isAllCaps = false
            setOnClickListener { stopSelf() }
        })
        val params = WindowManager.LayoutParams(
            dp(230), -2, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8)
            y = dp(70)
        }
        wm!!.addView(panel, params)
        header.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = e.rawX; sy = e.rawY; ox = params.x; oy = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = ox + (e.rawX - sx).toInt()
                        params.y = oy + (e.rawY - sy).toInt()
                        wm?.updateViewLayout(panel, params)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun process() {
        val img = reader?.acquireLatestImage() ?: return
        try {
            val plane = img.planes[0]
            val buf = plane.buffer
            val pixel = plane.pixelStride
            val row = plane.rowStride
            val padded = Bitmap.createBitmap(row / pixel, img.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buf)
            val frame = Bitmap.createBitmap(padded, 0, 0, img.width, img.height)
            padded.recycle()
            val found = detect(frame)
            frame.recycle()
            val cue = found.firstOrNull { it.cue }
            if (cue != null) {
                // Use the playable table region, not the min/max extents of detected balls.
                // Ball extents shrink around the current layout and produce incorrect pocket positions.
                val tableWidth = img.width * 0.92f
                val tableHeight = tableWidth * 0.50f
                val centerY = img.height * 0.52f
                val left = (img.width - tableWidth) / 2f
                val top = (centerY - tableHeight / 2f).coerceAtLeast(0f)
                val b = RectF(left, top, left + tableWidth,
                    (top + tableHeight).coerceAtMost(img.height.toFloat()))
                val inset = cue.r * 0.7f
                val pockets = listOf(
                    Vec(b.left + inset, b.top + inset),
                    Vec((b.left + b.right) / 2f, b.top + inset),
                    Vec(b.right - inset, b.top + inset),
                    Vec(b.right - inset, b.bottom - inset),
                    Vec((b.left + b.right) / 2f, b.bottom - inset),
                    Vec(b.left + inset, b.bottom - inset)
                )
                val plans = TrajectoryEngine.calculate(cue, found, pockets, b)
                val best = plans.firstOrNull()
                val status = if (best == null) "توپ سفید شناسایی شد؛ مسیر پیدا نشد" else if (best.blocked) "مسیر پیشنهادی احتمالاً مسدود است • توپ‌ها: ${found.size}" else "تحلیل تقریبی آماده • توپ‌ها: ${found.size} • گزینه‌ها: ${plans.size}"
                guide?.post {
                    guidanceText?.text = status
                    guide?.balls = found
                    guide?.pockets = pockets
                    guide?.plans = plans
                    guide?.selectedPlanIndex = guide?.selectedPlanIndex?.coerceIn(0, (plans.size - 1).coerceAtLeast(0)) ?: 0
                    guide?.invalidate()
                }
            } else {
                guide?.post {
                    guidanceText?.text = "توپ سفید شناسایی نشد؛ میز را کامل در صفحه نگه دارید"
                    guide?.balls = found
                    guide?.plans = emptyList()
                    guide?.invalidate()
                }
            }
        } catch (_: Exception) {
        } finally {
            img.close()
        }
    }

    private fun detect(b: Bitmap): List<Ball> {
        val step = 5
        val cols = b.width / step
        val rows = b.height / step
        if (cols < 2 || rows < 2) return emptyList()
        val colors = IntArray(cols * rows)
        val hist = HashMap<Int, Int>()
        for (y in 0 until rows) for (x in 0 until cols) {
            val c = b.getPixel(x * step, y * step)
            colors[y * cols + x] = c
            val k = ((c shr 19 and 31) shl 10) or ((c shr 11 and 31) shl 5) or (c shr 3 and 31)
            hist[k] = (hist[k] ?: 0) + 1
        }
        val key = hist.maxByOrNull { it.value }?.key ?: 0
        val tr = (key shr 10 and 31) * 8
        val tg = (key shr 5 and 31) * 8
        val tb = (key and 31) * 8
        val seen = BooleanArray(colors.size)
        val balls = mutableListOf<Ball>()
        for (i in colors.indices) {
            if (seen[i]) continue
            val c = colors[i]
            val r = c shr 16 and 255; val g = c shr 8 and 255; val bl = c and 255
            if (sqrt(((r-tr)*(r-tr)+(g-tg)*(g-tg)+(bl-tb)*(bl-tb)).toDouble()) < 65) {
                seen[i] = true; continue
            }
            val q = ArrayDeque<Int>(); q.add(i); seen[i] = true
            var minx = i % cols; var maxx = minx; var miny = i / cols; var maxy = miny
            var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
            while (q.isNotEmpty()) {
                val z = q.removeFirst(); val x = z % cols; val y = z / cols; val cc = colors[z]
                sr += cc shr 16 and 255; sg += cc shr 8 and 255; sb += cc and 255; n++
                minx = min(minx, x); maxx = max(maxx, x); miny = min(miny, y); maxy = max(maxy, y)
                for (nz in intArrayOf(z-1, z+1, z-cols, z+cols)) {
                    if (nz !in colors.indices || seen[nz] || abs(nz / cols - y) > 1) continue
                    seen[nz] = true
                    val nc = colors[nz]; val nr = nc shr 16 and 255; val ng = nc shr 8 and 255; val nb = nc and 255
                    if (sqrt(((nr-tr)*(nr-tr)+(ng-tg)*(ng-tg)+(nb-tb)*(nb-tb)).toDouble()) > 65) q.add(nz)
                }
            }
            val ww = (maxx-minx+1)*step; val hh = (maxy-miny+1)*step; val d = max(ww, hh).toFloat()
            if (d in 12f..b.width*.07f && ww.toFloat()/hh in .65f..1.5f && n > 2) {
                val ar = (sr/n).toInt(); val ag = (sg/n).toInt(); val ab = (sb/n).toInt()
                balls.add(Ball(Vec((minx+maxx)*step/2f, (miny+maxy)*step/2f), d/2,
                    ar > 185 && ag > 185 && ab > 185))
            }
        }
        return balls.take(20)
    }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel("poolguide", "Pool Guide", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return Notification.Builder(this, if (Build.VERSION.SDK_INT >= 26) "poolguide" else "")
            .setContentTitle("Pool Aim Guide فعال است")
            .setSmallIcon(android.R.drawable.ic_menu_info_details).build()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        runCatching { guide?.let { wm?.removeView(it) } }
        runCatching { panel?.let { wm?.removeView(it) } }
        runCatching { vd?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
    }
}