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
    private var guidanceText: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private val processing = AtomicBoolean(false)
    private var gameVisible = false
    private var lastForegroundPackage: String? = null
    // Previous frame is used only for light positional stabilization.
    private var previousBalls: List<Ball> = emptyList()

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
        tool("روشن / خاموش کردن همه خطوط", true) { guide?.showAllPaths = it }
        tool("ایم اسیست / خط نشانه", true) { guide?.showAim = it }
        tool("مسیر توپ هدف", true) { guide?.showObjectPath = it }
        tool("مسیر توپ سفید بعد از ضربه", true) { guide?.showCueAfter = it }
        tool("ادامه خط نشانه تا جلوتر", true) { guide?.showExtendedAim = it }
        tool("نمایش توپ‌ها و جیب‌ها", true) { guide?.showBalls = it }
        tool("علامت نقطه برخورد", true) { guide?.showCollisionMarker = it }
        tool("علامت مقصد توپ هدف", true) { guide?.showObjectDestination = it }
        tool("علامت برخورد توپ سفید با باند", true) { guide?.showCueRailMarker = it }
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
            text = "در انتظار تشخیص میز و توپ‌ها..."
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
            // Restrict detection to the expected playing-table area. This avoids
            // treating score labels, buttons and decorative UI as extra balls.
            val tableWidth = img.width * 0.92f
            val tableHeight = tableWidth * 0.50f
            val centerY = img.height * 0.52f
            val left = (img.width - tableWidth) / 2f
            val top = (centerY - tableHeight / 2f).coerceAtLeast(0f)
            val b = RectF(left, top, left + tableWidth,
                (top + tableHeight).coerceAtMost(img.height.toFloat()))
            val detected = detect(frame, b)
            val found = stabilizeBalls(detected)
            frame.recycle()
            val cue = found.firstOrNull { it.cue }
            if (cue != null) {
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
                    guide?.selectedPlanIndex = guide?.selectedPlanIndex?.coerceIn(0, ((guide?.visiblePlans?.size ?: 0) - 1).coerceAtLeast(0)) ?: 0
                    guide?.invalidate()
                }
            } else {
                guide?.post {
                    guidanceText?.text = "توپ سفید تشخیص داده نشد • اجسام پیدا شده: ${found.size} • میز را کامل در صفحه نگه دارید"
                    guide?.balls = found
                    guide?.pockets = emptyList()
                    guide?.plans = emptyList()
                    guide?.invalidate()
                }
            }
        } catch (_: Exception) {
            guide?.post { guidanceText?.text = "خطا در پردازش تصویر؛ راهنما دوباره تلاش می‌کند" }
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
        // Sample only the table ROI. A compact grid keeps CPU and allocations low
        // while preserving enough resolution for normal pool-ball sizes.
        val step = 5
        val x0 = region.left.toInt().coerceIn(0, bitmap.width - 1)
        val y0 = region.top.toInt().coerceIn(0, bitmap.height - 1)
        val x1 = region.right.toInt().coerceIn(x0 + 1, bitmap.width)
        val y1 = region.bottom.toInt().coerceIn(y0 + 1, bitmap.height)
        val cols = (x1 - x0) / step
        val rows = (y1 - y0) / step
        if (cols < 2 || rows < 2) return emptyList()

        val pixels = IntArray(cols * rows)
        val histogram = HashMap<Int, Int>(256)
        var index = 0
        for (gy in 0 until rows) {
            val py = y0 + gy * step
            for (gx in 0 until cols) {
                val color = bitmap.getPixel(x0 + gx * step, py)
                pixels[index++] = color
                val key = ((color shr 19 and 31) shl 10) or
                    ((color shr 11 and 31) shl 5) or (color shr 3 and 31)
                histogram[key] = (histogram[key] ?: 0) + 1
            }
        }

        val dominant = histogram.maxByOrNull { it.value }?.key ?: return emptyList()
        val bgR = (dominant shr 10 and 31) * 8
        val bgG = (dominant shr 5 and 31) * 8
        val bgB = (dominant and 31) * 8
        val seen = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        val candidates = ArrayList<Pair<Ball, Float>>(16)

        for (i in pixels.indices) {
            if (seen[i]) continue
            val color = pixels[i]
            val red = color shr 16 and 255
            val green = color shr 8 and 255
            val blue = color and 255
            val dr = red - bgR
            val dg = green - bgG
            val db = blue - bgB
            if (sqrt((dr * dr + dg * dg + db * db).toFloat()) < 65f) {
                seen[i] = true
                continue
            }

            var head = 0
            var tail = 0
            queue[tail++] = i
            seen[i] = true
            var minX = i % cols
            var maxX = minX
            var minY = i / cols
            var maxY = minY
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0

            while (head < tail) {
                val current = queue[head++]
                val px = current % cols
                val py = current / cols
                val pc = pixels[current]
                sumR += pc shr 16 and 255
                sumG += pc shr 8 and 255
                sumB += pc and 255
                count++
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py

                // Four-connected flood fill without allocating a neighbor array
                // for every sampled pixel.
                val leftIndex = if (px > 0) current - 1 else -1
                val rightIndex = if (px + 1 < cols) current + 1 else -1
                val upIndex = if (py > 0) current - cols else -1
                val downIndex = if (py + 1 < rows) current + cols else -1
                if (leftIndex >= 0 && !seen[leftIndex]) {
                    val nc = pixels[leftIndex]
                    val nr = (nc shr 16 and 255) - bgR
                    val ng = (nc shr 8 and 255) - bgG
                    val nb = (nc and 255) - bgB
                    if (sqrt((nr * nr + ng * ng + nb * nb).toFloat()) >= 65f) {
                        seen[leftIndex] = true
                        queue[tail++] = leftIndex
                    }
                }
                if (rightIndex >= 0 && !seen[rightIndex]) {
                    val nc = pixels[rightIndex]
                    val nr = (nc shr 16 and 255) - bgR
                    val ng = (nc shr 8 and 255) - bgG
                    val nb = (nc and 255) - bgB
                    if (sqrt((nr * nr + ng * ng + nb * nb).toFloat()) >= 65f) {
                        seen[rightIndex] = true
                        queue[tail++] = rightIndex
                    }
                }
                if (upIndex >= 0 && !seen[upIndex]) {
                    val nc = pixels[upIndex]
                    val nr = (nc shr 16 and 255) - bgR
                    val ng = (nc shr 8 and 255) - bgG
                    val nb = (nc and 255) - bgB
                    if (sqrt((nr * nr + ng * ng + nb * nb).toFloat()) >= 65f) {
                        seen[upIndex] = true
                        queue[tail++] = upIndex
                    }
                }
                if (downIndex >= 0 && !seen[downIndex]) {
                    val nc = pixels[downIndex]
                    val nr = (nc shr 16 and 255) - bgR
                    val ng = (nc shr 8 and 255) - bgG
                    val nb = (nc and 255) - bgB
                    if (sqrt((nr * nr + ng * ng + nb * nb).toFloat()) >= 65f) {
                        seen[downIndex] = true
                        queue[tail++] = downIndex
                    }
                }
            }

            val width = (maxX - minX + 1) * step
            val height = (maxY - minY + 1) * step
            val diameter = max(width, height).toFloat()
            val aspect = width.toFloat() / height.coerceAtLeast(1)
            val fillRatio = count.toFloat() / ((maxX - minX + 1) * (maxY - minY + 1))
            val avgR = (sumR / count).toInt()
            val avgG = (sumG / count).toInt()
            val avgB = (sumB / count).toInt()
            val maxChannel = max(avgR, max(avgG, avgB))
            val minChannel = min(avgR, min(avgG, avgB))
            val expectedDiameter = region.width() / 30f
            // Filter components using the expected physical ball size and
            // near-circular geometry, rather than accepting arbitrary blobs.
            val roundness = min(width, height).toFloat() /
                max(width, height).coerceAtLeast(1)
            if (diameter in (expectedDiameter * 0.55f)..(expectedDiameter * 1.65f) &&
                roundness >= 0.76f && fillRatio >= 0.34f && count >= 6) {
                val ball = Ball(
                    Vec(x0 + (minX + maxX) * step / 2f,
                        y0 + (minY + maxY) * step / 2f),
                    diameter / 2f,
                    false
                )
                // Choose one cue candidate after geometric filtering, instead
                // of marking every bright striped ball as the cue.
                val spread = maxChannel - minChannel
                val whiteScore = if (minChannel > 185 && spread < 65)
                    minChannel.toFloat() - spread * 0.9f
                else Float.NEGATIVE_INFINITY
                candidates.add(ball to whiteScore)
            }
        }
        val ordered = candidates.sortedByDescending { it.first.r }.take(20)
        val cueIndex = ordered.indices
            .filter { ordered[it].second.isFinite() && ordered[it].second >= 150f }
            .maxByOrNull { ordered[it].second }
        return ordered.mapIndexed { index, candidate ->
            if (index == cueIndex) candidate.first.copy(cue = true) else candidate.first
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
        panelParams = null
        runCatching { vd?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
    }
}