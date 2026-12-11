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
        }
        if (showObjectPath) {
            p.color = Color.GREEN
            p.strokeWidth = 5f
            c.drawLine(best.objectStart.x, best.objectStart.y, best.pocket.x, best.pocket.y, p)
            p.style = Paint.Style.FILL
            c.drawCircle(best.pocket.x, best.pocket.y, 7f, p)
        }
        if (showCueAfter) {
            p.style = Paint.Style.STROKE
            p.color = Color.MAGENTA
            p.strokeWidth = 3f
            c.drawLine(best.ghost.x, best.ghost.y, best.cueAfter.x, best.cueAfter.y, p)
            c.drawLine(best.cueAfter.x, best.cueAfter.y, best.cueEnd.x, best.cueEnd.y, p)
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