package com.amir.poolaimassist

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var overlayState: TextView
    private lateinit var usageState: TextView
    private val gamePackage = "com.miniclip.eightballpool"
    private val bg = Color.rgb(13, 18, 28)
    private val card = Color.rgb(25, 33, 47)
    private val accent = Color.rgb(0, 153, 190)

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun button(title: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                if (primary) accent else Color.rgb(48, 61, 80)
            ))
            setOnClickListener { action() }
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        setBackgroundColor(card)
    }

    private fun openGame() {
        val launch = packageManager.getLaunchIntentForPackage(gamePackage)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
            status.text = "راهنما فعال است؛ بازی باز شد."
        } else {
            status.text = "بازی نصب نیست؛ صفحه نصب باز می‌شود."
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$gamePackage")))
        }
    }

    private val capture = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, OverlayService::class.java)
                .putExtra("code", result.resultCode)
                .putExtra("data", result.data)
            startForegroundService(serviceIntent)
            openGame()
        } else {
            status.text = "اجازه ضبط صفحه داده نشد؛ برای تحلیل میز باید آن را تأیید کنی."
        }
    }

    private fun refreshPermissionState() {
        val overlayOk = Settings.canDrawOverlays(this)
        val usageOk = hasUsageAccess()
        overlayState.text = if (overlayOk) "● مجوز نمایش شناور فعال است" else "○ مجوز نمایش شناور لازم است"
        overlayState.setTextColor(if (overlayOk) Color.rgb(112, 220, 160) else Color.rgb(255, 190, 90))
        usageState.text = if (usageOk) "● دسترسی تشخیص بازی فعال است" else "○ دسترسی تشخیص بازی لازم است"
        usageState.setTextColor(if (usageOk) Color.rgb(112, 220, 160) else Color.rgb(255, 190, 90))
    }

    override fun onResume() {
        super.onResume()
        if (::overlayState.isInitialized) refreshPermissionState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(24))
        }

        content.addView(label("POOL AIM GUIDE", 12f, Color.rgb(110, 195, 220), true))
        content.addView(label("راهنمای نشانه‌گیری", 27f, Color.WHITE, true))
        content.addView(label(
            "خطوط مسیر و نقاط برخورد را روی میز بازی نمایش بده.",
            14f, Color.LTGRAY
        ).apply { setPadding(0, dp(5), 0, dp(18)) })

        val permissionCard = card()
        permissionCard.addView(label("آماده‌سازی اولیه", 18f, Color.WHITE, true))
        overlayState = label("", 13f, Color.WHITE).apply { setPadding(0, dp(10), 0, dp(4)) }
        usageState = label("", 13f, Color.WHITE).apply { setPadding(0, dp(4), 0, dp(12)) }
        permissionCard.addView(overlayState)
        permissionCard.addView(usageState)
        permissionCard.addView(button("فعال‌کردن نمایش روی برنامه‌ها") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            }
        })
        permissionCard.addView(button("فعال‌کردن دسترسی تشخیص بازی") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        })
        content.addView(permissionCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(14)
        })

        val startCard = card()
        startCard.addView(label("شروع راهنما", 18f, Color.WHITE, true))
        startCard.addView(label(
            "بعد از تأیید دو مجوز بالا، اجازه ضبط صفحه را بده. پنل کنترل روی صفحه می‌ماند؛ خطوط وقتی بازی 8 Ball Pool باز است و توپ‌ها تشخیص داده شوند نمایش داده می‌شوند. در پنل، اول «تنظیم محل ۶ جیب میز» را بزن و شش جیب را به ترتیب لمس کن.",
            13f, Color.LTGRAY
        ).apply { setPadding(0, dp(8), 0, dp(10)) })
        startCard.addView(button("شروع و ورود به 8 Ball Pool", true) {
            if (!Settings.canDrawOverlays(this)) {
                status.text = "ابتدا مجوز نمایش روی برنامه‌ها را فعال کن."
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            } else if (!hasUsageAccess()) {
                status.text = "ابتدا دسترسی تشخیص بازی را فعال کن."
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } else {
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                capture.launch(manager.createScreenCaptureIntent())
            }
        })
        startCard.addView(button("توقف راهنما") {
            stopService(Intent(this, OverlayService::class.java))
            status.text = "درخواست توقف راهنما ارسال شد."
        })
        content.addView(startCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(14)
        })

        val infoCard = card()
        infoCard.addView(label("راهنما چه چیزهایی نشان می‌دهد؟", 17f, Color.WHITE, true))
        infoCard.addView(label(
            "• خط نشانه و امتداد آن تا باند\n• نقطه برخورد توپ سفید با توپ هدف\n• مسیر توپ هدف به سمت پاکت\n• مسیر تقریبی توپ سفید پس از برخورد\n• گزینه‌های بانکی و ترکیبی، در صورت تشخیص مناسب توپ‌ها\n• کالیبراسیون دستی شش جیب برای دقت بهتر مقصدها\n• دکمهٔ روشن/خاموش واضح و تنظیم ضخامت خطوط",
            13f, Color.LTGRAY
        ).apply { setPadding(0, dp(9), 0, 0) })
        content.addView(infoCard)

        status = label("وضعیت: آماده", 12f, Color.rgb(150, 205, 220))
            .apply { setPadding(dp(2), dp(14), dp(2), dp(4)) }
        content.addView(status)
        content.addView(label(
            "توجه: تحلیل از تصویر صفحه انجام می‌شود؛ تشخیص توپ و فیزیک ضربه هنوز تقریبی است و قدرت و چرخش را خودکار نمی‌خواند.",
            11f, Color.GRAY
        ).apply { setPadding(dp(2), dp(8), dp(2), 0) })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshPermissionState()
    }
}
