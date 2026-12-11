package com.amir.poolaimassist

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.*

class OverlayView(c: Context) : View(c) {
    @Volatile var plans: List<PathPlan> = emptyList()
    @Volatile var balls: List<Ball> = emptyList()
    @Volatile var pockets: List<Vec> = emptyList()
    @Volatile var showAim = true
    @Volatile var showObjectPath = true
    @Volatile var showCueAfter = true
    @Volatile var showBank = true
    @Volatile var showBalls = true
    @Volatile var showExtendedAim = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun marker(c: Canvas, point: Vec, color: Int, label: String, radius: Float = 12f) {
        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = 4f
        c.drawCircle(point.x, point.y, radius, p)
        c.drawLine(point.x - radius * 1.6f, point.y, point.x + radius * 1.6f, point.y, p)
        c.drawLine(point.x, point.y - radius * 1.6f, point.x, point.y + radius * 1.6f, p)
        p.style = Paint.Style.FILL
        p.textSize = 25f
        p.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        c.drawText(label, point.x + radius + 7f, point.y - radius - 5f, p)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (showBalls) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f
            balls.forEach {
                p.color = if (it.cue) Color.WHITE else Color.LTGRAY
                c.drawCircle(it.p.x, it.p.y, it.r, p)
            }
            p.color = Color.CYAN
            pockets.forEach { c.drawCircle(it.x, it.y, 15f, p) }
        }
        val best = plans.firstOrNull() ?: return
        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        if (showAim) {
            p.color = if (best.blocked) Color.RED else Color.YELLOW
            c.drawLine(best.cueStart.x, best.cueStart.y, best.ghost.x, best.ghost.y, p)
            if (showExtendedAim) {
                val direction = (best.ghost - best.cueStart).unit()
                val end = best.ghost + direction * 220f
                p.strokeWidth = 2.5f
                c.drawLine(best.ghost.x, best.ghost.y, end.x, end.y, p)
            }
            // Exact geometric contact (ghost-ball) marker for the estimated collision.
            marker(c, best.ghost, Color.YELLOW, "برخورد", 13f)
        }
        if (showObjectPath) {
            p.color = Color.GREEN
            p.strokeWidth = 5f
            c.drawLine(best.objectStart.x, best.objectStart.y, best.pocket.x, best.pocket.y, p)
            // Predicted destination of the object ball along the selected pocket line.
            marker(c, best.pocket, Color.GREEN, "پایان توپ هدف", 14f)
        }
        if (showCueAfter) {
            p.style = Paint.Style.STROKE
            p.color = Color.MAGENTA
            p.strokeWidth = 4f
            c.drawLine(best.ghost.x, best.ghost.y, best.cueAfter.x, best.cueAfter.y, p)
            c.drawLine(best.cueAfter.x, best.cueAfter.y, best.cueEnd.x, best.cueEnd.y, p)
            marker(c, best.cueEnd, Color.MAGENTA, "پایان توپ سفید", 14f)
        }
        if (showBank && best.bank) {
            p.color = Color.CYAN
            p.strokeWidth = 4f
            c.drawLine(best.objectStart.x, best.objectStart.y,
                (best.objectStart.x + best.pocket.x) / 2f,
                (best.objectStart.y + best.pocket.y) / 2f, p)
        }
    }
}