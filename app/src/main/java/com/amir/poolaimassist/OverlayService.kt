package com.amir.poolaimassist

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ServiceInfo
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
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.*
import java.util.concurrent.atomic.AtomicBoolean
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

class OverlayService : Service() {
    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var guide: OverlayView? = null
    private var wm: WindowManager? = null
    private var panel: LinearLayout? = null
    private var panelBody: LinearLayout? = null
    private var panelScroll: ScrollView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelCollapsed = false
    private var panelLarge = false
    private var calibrationView: View? = null
    private var guidanceText: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private val processing = AtomicBoolean(false)
    private var gameVisible = false
    private var lastForegroundPackage: String? = null
    // Previous frame is used only for light positional stabilization.
    private var previousBalls: List<Ball> = emptyList()
    private var openCvReady = false

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(7, notification())
        }
        val code = i?.getIntExtra("code", -1) ?: -1
        @Suppress("DEPRECATION")
        val data = i?.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY
        projection = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
            .getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, handler)

        openCvReady = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
        workerThread = HandlerThread("PoolGuideVision", android.os.Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }
        workerHandler = Handler(workerThread!!.looper)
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
        if (!openCvReady) guidanceText?.text = "موتور تشخیص تصویر بارگذاری نشد؛ خطوط محاسبه نمی‌شوند."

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
                val visible = isGameForeground()
                if (visible != gameVisible) {
                    gameVisible = visible
                    guide?.visibility = if (visible) View.VISIBLE else View.GONE
                    panel?.visibility = View.VISIBLE
                }
                if (!visible) guidanceText?.text = "بازی 8 Ball Pool را باز کنید؛ پنل راهنما آماده است."
                if (visible && processing.compareAndSet(false, true)) {
                    workerHandler?.post {
                        try { process() } finally { processing.set(false) }
                    }
                }
                handler.postDelayed(this, 350)
            }
        })
        return START_NOT_STICKY
    }

    private fun isGameForeground(): Boolean {
        val usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - 30_000L, now)
        val event = UsageEvents.Event()
        var latestPackage: String? = lastForegroundPackage
        var latestTime = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                if (event.timeStamp >= latestTime) {
                    latestTime = event.timeStamp
                    latestPackage = event.packageName
                }
            } else if (event.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                if (event.timeStamp >= latestTime) {
                    latestTime = event.timeStamp
                    latestPackage = null
                }
            }
        }
        if (latestTime > 0L) lastForegroundPackage = latestPackage
        return lastForegroundPackage == "com.miniclip.eightballpool"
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
            setPadding(8, 5, 5, 5)
            setBackgroundColor(Color.rgb(13, 105, 150))
        }
        val headerTitle = TextView(this).apply {
            text = "POOL AIM"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        header.addView(headerTitle, LinearLayout.LayoutParams(0, -2, 1f))
        fun headerButton(caption: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = caption
                textSize = 12f
                minWidth = dp(38)
                minimumWidth = dp(38)
                setPadding(0, 0, 0, 0)
                isAllCaps = false
                setOnClickListener { action() }
            }
        }
        var collapseButton: Button? = null
        collapseButton = headerButton("−") {
            panelCollapsed = !panelCollapsed
            panelBody?.visibility = if (panelCollapsed) View.GONE else View.VISIBLE
            panelScroll?.visibility = if (panelCollapsed) View.GONE else View.VISIBLE
            headerTitle.text = if (panelCollapsed) "🎱 راهنما" else "POOL AIM"
            collapseButton?.text = if (panelCollapsed) "باز" else "−"
            panelParams?.let { lp ->
                lp.width = if (panelCollapsed) dp(160) else if (panelLarge) dp(290) else dp(240)
                wm?.updateViewLayout(panel, lp)
            }
        }
        val sizeButton = headerButton("↕") {
            panelLarge = !panelLarge
            panelScroll?.layoutParams = panelScroll?.layoutParams?.apply {
                height = dp(if (panelLarge) 560 else 410)
            }
            panelParams?.let { lp ->
                lp.width = if (panelCollapsed) dp(160) else if (panelLarge) dp(290) else dp(240)
                wm?.updateViewLayout(panel, lp)
            }
        }
        val closeButton = headerButton("×") { stopSelf() }
        header.addView(collapseButton!!)
        header.addView(sizeButton)
        header.addView(closeButton)
        panelScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(panelBody)
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(dark)
            addView(header)
            addView(panelScroll, LinearLayout.LayoutParams(-1, dp(410)))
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
        var allPathsEnabled = true
        val masterToggle = Button(this).apply {
            text = "⏻  راهنمای مسیر: روشن"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(20, 125, 78))
            setOnClickListener {
                allPathsEnabled = !allPathsEnabled
                guide?.showAllPaths = allPathsEnabled
                text = if (allPathsEnabled) "⏻  راهنمای مسیر: روشن" else "⏻  راهنمای مسیر: خاموش"
                setBackgroundColor(if (allPathsEnabled) Color.rgb(20, 125, 78) else Color.rgb(145, 55, 55))
                guide?.invalidate()
            }
        }
        panelBody!!.addView(masterToggle, LinearLayout.LayoutParams(-1, 50).apply { bottomMargin = 6 })
        panelBody!!.addView(Button(this).apply {
            text = "تنظیم محل ۶ جیب میز"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(38, 91, 135))
            setOnClickListener { startPocketCalibration() }
        }, LinearLayout.LayoutParams(-1, 46).apply { bottomMargin = 6 })
        panelBody!!.addView(TextView(this).apply {
            text = "خطوط اصلی"
            setTextColor(Color.rgb(110, 195, 220))
            textSize = 12f
            setPadding(4, 8, 4, 3)
        })
        tool("خط نشانه‌گیری توپ سفید", true) { guide?.showAim = it }
        tool("مسیر توپ هدف", true) { guide?.showObjectPath = it }
        tool("مسیر توپ سفید بعد از ضربه", true) { guide?.showCueAfter = it }
        tool("ادامه خط نشانه تا جلوتر", true) { guide?.showExtendedAim = it }
        tool("نمایش توپ‌ها و جیب‌ها", true) { guide?.showBalls = it }
        panelBody!!.addView(TextView(this).apply {
            text = "نشانگرهای برخورد و مقصد"
            setTextColor(Color.rgb(110, 195, 220))
            textSize = 12f
            setPadding(4, 8, 4, 3)
        })
        tool("علامت نقطه برخورد", true) { guide?.showCollisionMarker = it }
        tool("علامت مقصد توپ هدف", true) { guide?.showObjectDestination = it }
        tool("علامت برخورد توپ سفید با باند", true) { guide?.showCueRailMarker = it }
        panelBody!!.addView(TextView(this).apply {
            text = "ضربه‌های ویژه"
            setTextColor(Color.rgb(110, 195, 220))
            textSize = 12f
            setPadding(4, 8, 4, 3)
        })
        tool("راهنمای ضربه بانکی", true) { guide?.showBank = it }
        tool("راهنمای ضربه ترکیبی", true) { guide?.showCombo = it }
        val routeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        routeRow.addView(Button(this).apply {
            text = "مسیر قبلی"
            isAllCaps = false
            setOnClickListener {
                val g = guide ?: return@setOnClickListener
                if (g.visiblePlans.isNotEmpty()) {
                    g.selectedPlanIndex = (g.selectedPlanIndex - 1).coerceAtLeast(0)
                    guidanceText?.text = "مسیر انتخابی: ${g.selectedPlanIndex + 1} از ${g.visiblePlans.size}"
                    g.invalidate()
                }
            }
        }, LinearLayout.LayoutParams(0, 42, 1f))
        routeRow.addView(Button(this).apply {
            text = "مسیر بعدی"
            isAllCaps = false
            setOnClickListener {
                val g = guide ?: return@setOnClickListener
                if (g.visiblePlans.isNotEmpty()) {
                    g.selectedPlanIndex = (g.selectedPlanIndex + 1).coerceAtMost(g.visiblePlans.lastIndex)
                    guidanceText?.text = "مسیر انتخابی: ${g.selectedPlanIndex + 1} از ${g.visiblePlans.size}"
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
            text = "در انتظار تشخیص توپ‌ها..."
            setTextColor(Color.rgb(150, 220, 235))
            textSize = 12f
            setPadding(7, 9, 7, 9)
            setBackgroundColor(Color.rgb(35, 44, 58))
        }
        panelBody!!.addView(guidanceText)
        panelBody!!.addView(TextView(this).apply {
            text = "سه خط راهنما: سفید تا نقطه برخورد، توپ هدف تا مقصد، و مسیر توپ سفید پس از برخورد. نشانگر صورتی محل تخمینی برخورد توپ سفید با باند است، نه محل توقف آن. قدرت و چرخش خودکار خوانده نمی‌شود."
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
            dp(240), -2, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8)
            y = dp(70)
        }
        panelParams = params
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

    private fun startPocketCalibration() {
        if (calibrationView != null) return
        panel?.visibility = View.GONE
        val labels = listOf(
            "۱ از ۶: جیب بالا سمت چپ را لمس کن",
            "۲ از ۶: جیب وسطِ بالا را لمس کن",
            "۳ از ۶: جیب بالا سمت راست را لمس کن",
            "۴ از ۶: جیب پایین سمت راست را لمس کن",
            "۵ از ۶: جیب وسطِ پایین را لمس کن",
            "۶ از ۶: جیب پایین سمت چپ را لمس کن"
        )
        val points = mutableListOf<Vec>()
        val overlay = object : View(this) {
            private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(125, 0, 0, 0) }
            private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.CYAN
                style = Paint.Style.STROKE
                strokeWidth = 5f
            }
            private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 25, 38) }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 25f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
                points.forEachIndexed { index, point ->
                    canvas.drawCircle(point.x, point.y, 19f, marker)
                    canvas.drawText("${index + 1}", point.x + 22f, point.y - 16f, textPaint)
                }
                val label = labels.getOrElse(points.size) { "کالیبراسیون تمام شد" }
                canvas.drawRoundRect(18f, 34f, width - 18f, 104f, 14f, 14f, panelPaint)
                canvas.drawText(label, 34f, 77f, textPaint)
                canvas.drawRoundRect(width - 116f, 118f, width - 18f, 166f, 10f, 10f, panelPaint)
                canvas.drawText("لغو", width - 86f, 150f, textPaint)
            }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_DOWN) {
                    if (event.x > width - 130f && event.y in 105f..180f) {
                        finishPocketCalibration(this, null)
                        return true
                    }
                    if (points.size < 6) {
                        points.add(Vec(event.x, event.y))
                        invalidate()
                        if (points.size == 6) postDelayed({
                            finishPocketCalibration(this, points.toList())
                        }, 350)
                    }
                }
                return true
            }
        }
        calibrationView = overlay
        val params = WindowManager.LayoutParams(
            -1, -1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        wm?.addView(overlay, params)
    }

    private fun finishPocketCalibration(view: View, points: List<Vec>?) {
        if (points != null && points.size == 6 && view.width > 0 && view.height > 0) {
            val encoded = points.joinToString(";") {
                "${it.x / view.width.toFloat()},${it.y / view.height.toFloat()}"
            }
            getSharedPreferences("pool_aim_guide", MODE_PRIVATE)
                .edit().putString("pockets_normalized", encoded).apply()
            guidanceText?.text = "جای شش جیب ذخیره شد؛ مسیرها دقیق‌تر محاسبه می‌شوند."
        }
        runCatching { wm?.removeView(view) }
        calibrationView = null
        panel?.visibility = View.VISIBLE
    }

    private fun loadPocketCalibration(width: Int, height: Int): List<Vec>? {
        val raw = getSharedPreferences("pool_aim_guide", MODE_PRIVATE)
            .getString("pockets_normalized", null) ?: return null
        val points = raw.split(";").mapNotNull { item ->
            val parts = item.split(",")
            if (parts.size != 2) return@mapNotNull null
            val x = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].toFloatOrNull() ?: return@mapNotNull null
            Vec(x * width, y * height)
        }
        return points.takeIf { it.size == 6 }
    }

    private fun defaultTableBounds(width: Int, height: Int): RectF {
        val tableWidth = width * 0.92f
        val tableHeight = min(tableWidth * 0.50f, height * 0.84f)
        val centerY = height * 0.52f
        val left = (width - tableWidth) / 2f
        val top = (centerY - tableHeight / 2f).coerceAtLeast(0f)
        return RectF(left, top, left + tableWidth,
            (top + tableHeight).coerceAtMost(height.toFloat()))
    }

    private fun calibratedTableBounds(points: List<Vec>, width: Int, height: Int): RectF {
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        val pocketWidth = (maxX - minX).coerceAtLeast(width * 0.35f)
        val pocketHeight = (maxY - minY).coerceAtLeast(height * 0.18f)
        // Pocket centers sit slightly inside the table perimeter. Expand the
        // detection ROI just enough to include the cushions without UI chrome.
        val marginX = pocketWidth * 0.025f
        val marginY = pocketHeight * 0.055f
        val left = (minX - marginX).coerceIn(0f, width - 1f)
        val top = (minY - marginY).coerceIn(0f, height - 1f)
        val right = (maxX + marginX).coerceIn(left + 1f, width.toFloat())
        val bottom = (maxY + marginY).coerceIn(top + 1f, height.toFloat())
        return RectF(left, top, right, bottom)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun process() {
        if (!openCvReady) {
            guide?.post { guidanceText?.text = "موتور تشخیص تصویر بارگذاری نشد؛ برنامه را ببند و دوباره اجرا کن." }
            return
        }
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
            // Reuse the six-pocket calibration as a table locator as well as
            // pocket targets. This avoids searching the score bars and menus,
            // and removes the old fixed-center assumption on different displays.
            val calibratedPockets = loadPocketCalibration(img.width, img.height)
            val b = calibratedPockets?.let { calibratedTableBounds(it, img.width, img.height) }
                ?: defaultTableBounds(img.width, img.height)
            val detected = try { detect(frame, b) } finally { frame.recycle() }
            val found = stabilizeBalls(detected)
            val cue = found.firstOrNull { it.cue }
            if (cue != null) {
                val inset = cue.r * 0.7f
                val pockets = calibratedPockets ?: listOf(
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
                    guide?.selectedPlanIndex = guide?.selectedPlanIndex?.coerceIn(0, ((guide?.visiblePlans?.size ?: 0) - 1).coerceAtLeast(0)) ?: 0
                    guide?.invalidate()
                }
            } else {
                guide?.post {
                    guidanceText?.text = "توپ سفید تشخیص داده نشد • توپ‌های دایره‌ای: ${found.size} • میز را افقی و کامل نشان دهید"
                    guide?.balls = found
                    guide?.pockets = emptyList()
                    guide?.plans = emptyList()
                    guide?.invalidate()
                }
            }
        } catch (_: Exception) {
            guide?.post { guidanceText?.text = "خطا در تحلیل تصویر؛ مجوز ضبط صفحه و نمایش بازی را بررسی کنید" }
        } finally {
            img.close()
        }
    }

    private fun stabilizeBalls(current: List<Ball>): List<Ball> {
        if (current.isEmpty()) {
            previousBalls = emptyList()
            return current
        }
        val used = BooleanArray(previousBalls.size)
        val stable = current.map { ball ->
            var bestIndex = -1
            var bestDistance = Float.POSITIVE_INFINITY
            previousBalls.forEachIndexed { index, old ->
                if (!used[index]) {
                    val distance = (ball.p - old.p).len()
                    if (distance < bestDistance) {
                        bestDistance = distance
                        bestIndex = index
                    }
                }
            }
            if (bestIndex >= 0 && bestDistance < ball.r * 1.15f) {
                used[bestIndex] = true
                val old = previousBalls[bestIndex]
                Ball(
                    ball.p * 0.78f + old.p * 0.22f,
                    ball.r * 0.8f + old.r * 0.2f,
                    ball.cue
                )
            } else ball
        }
        previousBalls = stable
        return stable
    }

    private fun detect(bitmap: Bitmap, region: RectF): List<Ball> {
        if (!openCvReady) return emptyList()
        val x0 = region.left.toInt().coerceIn(0, bitmap.width - 1)
        val y0 = region.top.toInt().coerceIn(0, bitmap.height - 1)
        val x1 = region.right.toInt().coerceIn(x0 + 1, bitmap.width)
        val y1 = region.bottom.toInt().coerceIn(y0 + 1, bitmap.height)
        val crop = Bitmap.createBitmap(bitmap, x0, y0, x1 - x0, y1 - y0)
        val rgba = Mat()
        val small = Mat()
        val hsv = Mat()
        val gray = Mat()
        val mask = Mat()
        val circles = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(5.0, 5.0))
        val contours = ArrayList<org.opencv.core.MatOfPoint>()
        val hierarchy = Mat()
        try {
            Utils.bitmapToMat(crop, rgba)
            // Bound CPU cost on mid-range phones: vision runs on a normalized,
            // at-most-1200px-wide copy; final coordinates are mapped back to screen pixels.
            val scale = min(1.0, 900.0 / max(rgba.cols(), rgba.rows()).toDouble())
            if (scale < 0.999) {
                Imgproc.resize(rgba, small, org.opencv.core.Size(), scale, scale, Imgproc.INTER_AREA)
            } else {
                rgba.copyTo(small)
            }
            Imgproc.cvtColor(small, hsv, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.medianBlur(gray, gray, 5)

            val expectedRadius = region.width().toDouble() / 64.0 * scale
            val minRadius = max(5, (expectedRadius * 0.55).toInt())
            val maxRadius = max(minRadius + 2, (expectedRadius * 1.55).toInt())
            val candidates = ArrayList<Pair<Ball, Float>>(24)

            // Hough catches the white cue ball and dark/low-saturation balls.
            Imgproc.HoughCircles(
                gray, circles, Imgproc.HOUGH_GRADIENT,
                1.15, expectedRadius * 1.55,
                90.0, 24.0, minRadius, maxRadius
            )
            for (i in 0 until circles.cols()) {
                val v = circles.get(0, i) ?: continue
                if (v.size >= 3) {
                    val cx = v[0] / scale + x0
                    val cy = v[1] / scale + y0
                    val radius = v[2] / scale
                    if (radius > 0.0) candidates.add(
                        Ball(Vec(cx.toFloat(), cy.toFloat()), radius.toFloat(), false) to 0f
                    )
                }
            }

            // HSV segmentation complements Hough: colored solids and stripe bands
            // remain detectable even when their outer edge has weak grayscale contrast.
            Core.inRange(
                hsv,
                org.opencv.core.Scalar(0.0, 62.0, 48.0),
                org.opencv.core.Scalar(180.0, 255.0, 255.0),
                mask
            )
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.findContours(
                mask, contours, hierarchy,
                Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE
            )
            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                if (area < expectedRadius * expectedRadius * 1.4 ||
                    area > expectedRadius * expectedRadius * 18.0) continue
                val contour2f = org.opencv.core.MatOfPoint2f(*contour.toArray())
                try {
                    val perimeter = Imgproc.arcLength(contour2f, true)
                    if (perimeter <= 0.0) continue
                    val circularity = 4.0 * Math.PI * area / (perimeter * perimeter)
                    if (circularity < 0.48) continue
                    val center = org.opencv.core.Point()
                    val radius = FloatArray(1)
                    Imgproc.minEnclosingCircle(contour2f, center, radius)
                    if (radius[0] < minRadius || radius[0] > maxRadius) continue
                    candidates.add(
                        Ball(
                            Vec((center.x / scale + x0).toFloat(), (center.y / scale + y0).toFloat()),
                            (radius[0] / scale).toFloat(), false
                        ) to 0f
                    )
                } finally {
                    contour2f.release()
                }
            }

            // Score whiteness over the whole visible ball, not one small patch.
            // Striped balls have a mixed white/colored ring; the cue ball is
            // consistently bright with low saturation around its circumference.
            // Cue-ball classification uses both the inner surface and the outer
            // ring. A striped object ball can have a bright white ring, but its
            // center usually remains colored; requiring both regions reduces
            // those false positives compared with a ring-only test.
            val scored = candidates.map { (ball, _) ->
                var ringWhite = 0
                var ringSamples = 0
                var coreWhite = 0
                var coreSamples = 0
                val hsvPixel = FloatArray(3)
                for (i in 0 until 24) {
                    val a = 2.0 * Math.PI * i / 24.0
                    val sx = (ball.p.x + cos(a).toFloat() * ball.r * 0.58f).roundToInt()
                    val sy = (ball.p.y + sin(a).toFloat() * ball.r * 0.58f).roundToInt()
                    if (sx !in 0 until bitmap.width || sy !in 0 until bitmap.height) continue
                    val color = bitmap.getPixel(sx, sy)
                    Color.RGBToHSV(Color.red(color), Color.green(color), Color.blue(color), hsvPixel)
                    if (hsvPixel[1] < 0.38f && hsvPixel[2] > 0.62f) ringWhite++
                    ringSamples++
                }
                for (i in 0 until 12) {
                    val a = 2.0 * Math.PI * i / 12.0
                    val sx = (ball.p.x + cos(a).toFloat() * ball.r * 0.27f).roundToInt()
                    val sy = (ball.p.y + sin(a).toFloat() * ball.r * 0.27f).roundToInt()
                    if (sx !in 0 until bitmap.width || sy !in 0 until bitmap.height) continue
                    val color = bitmap.getPixel(sx, sy)
                    Color.RGBToHSV(Color.red(color), Color.green(color), Color.blue(color), hsvPixel)
                    if (hsvPixel[1] < 0.43f && hsvPixel[2] > 0.60f) coreWhite++
                    coreSamples++
                }
                val ringRatio = if (ringSamples == 0) 0f else ringWhite.toFloat() / ringSamples
                val coreRatio = if (coreSamples == 0) 0f else coreWhite.toFloat() / coreSamples
                val cueScore = ringRatio * 0.62f + coreRatio * 0.38f
                ball to (cueScore + if (coreRatio < 0.45f) -0.18f else 0f)
            }

            // Merge duplicate Hough/contour candidates by center distance.
            val unique = ArrayList<Pair<Ball, Float>>(16)
            for (candidate in scored.sortedByDescending { it.first.r }) {
                val duplicateIndex = unique.indexOfFirst {
                    (it.first.p - candidate.first.p).len() <
                        min(it.first.r, candidate.first.r) * 1.05f
                }
                if (duplicateIndex < 0) unique.add(candidate)
                else if (candidate.second > unique[duplicateIndex].second) {
                    unique[duplicateIndex] = candidate
                }
            }
            val limited = unique.sortedByDescending { it.second }.take(16)
            val cueIndex = limited.indices
                .filter { limited[it].second >= 0.66f }
                .maxByOrNull { limited[it].second }
            return limited.mapIndexed { index, candidate ->
                if (index == cueIndex) candidate.first.copy(cue = true) else candidate.first
            }
        } finally {
            crop.recycle()
            rgba.release()
            small.release()
            hsv.release()
            gray.release()
            mask.release()
            circles.release()
            kernel.release()
            hierarchy.release()
            contours.forEach { it.release() }
        }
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
        workerHandler?.removeCallbacksAndMessages(null)
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
        runCatching { guide?.let { wm?.removeView(it) } }
        runCatching { panel?.let { wm?.removeView(it) } }
        runCatching { calibrationView?.let { wm?.removeView(it) } }
        calibrationView = null
        panelParams = null
        runCatching { vd?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
    }
}