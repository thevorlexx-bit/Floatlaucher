package com.example.floatlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

enum class Ic {
    MUSIC, CAMERA, APPS, BELL, PLAY, PAUSE, NEXT, PREV, HEART, BOLT, TIMER,
    FLIP, MOON, GRID, CLOSE, SEARCH, HOME, BACK, USER, RING, RATIO,
    DOWNLOAD, CHECK, LIST,
    DROP, FOOD, MIC, SEND, TORCH, ROBOT, GEAR
}

class Pal(val a: Int, val b: Int, val glow: Int)

object Cine {
    val WHITE = Pal(Color.parseColor("#FFFFFF"), Color.parseColor("#C9D1DC"), Color.parseColor("#66FFFFFF"))
    val VIOLET = Pal(Color.parseColor("#F3C6FF"), Color.parseColor("#8E5CFF"), Color.parseColor("#AA8E5CFF"))
    val AMBER = Pal(Color.parseColor("#FFF0C2"), Color.parseColor("#FF9F2E"), Color.parseColor("#AAFF9F2E"))
    val TEAL = Pal(Color.parseColor("#C9FFF3"), Color.parseColor("#12C7A5"), Color.parseColor("#AA12C7A5"))
    val PINK = Pal(Color.parseColor("#FFD0E6"), Color.parseColor("#FF3D8B"), Color.parseColor("#AAFF3D8B"))
    val RED = Pal(Color.parseColor("#FFC9C9"), Color.parseColor("#FF3B3B"), Color.parseColor("#AAFF3B3B"))
}

class IconView(
    ctx: Context,
    icon: Ic,
    private var pal: Pal = Cine.WHITE,
    private val padDp: Int = 0
) : View(ctx) {
    var icon: Ic = icon
        set(v) {
            field = v
            invalidate()
        }
    var filled = false
        set(v) {
            field = v
            invalidate()
        }

    private val dens = ctx.resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        pathEffect = CornerPathEffect(1.2f)
    }
    private val rect = RectF()
    private val path = Path()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setPalette(p: Pal) {
        pal = p
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val pad = padDp * dens
        val size = minOf(width, height) - 2 * pad
        if (size <= 0f) return
        val s = size / 24f
        c.save()
        c.translate((width - size) / 2f, (height - size) / 2f)
        c.scale(s, s)
        val sh = LinearGradient(0f, 0f, 24f, 24f, pal.a, pal.b, Shader.TileMode.CLAMP)
        stroke.shader = sh
        fill.shader = sh
        val gl = 3f * dens
        stroke.setShadowLayer(gl, 0f, 0f, pal.glow)
        fill.setShadowLayer(gl, 0f, 0f, pal.glow)
        when (icon) {
            Ic.PLAY -> {
                path.reset()
                path.moveTo(8f, 5f)
                path.lineTo(19f, 12f)
                path.lineTo(8f, 19f)
                path.close()
                c.drawPath(path, fill)
            }
            Ic.PAUSE -> {
                rect.set(6f, 5f, 10f, 19f)
                c.drawRoundRect(rect, 1.5f, 1.5f, fill)
                rect.set(14f, 5f, 18f, 19f)
                c.drawRoundRect(rect, 1.5f, 1.5f, fill)
            }
            Ic.NEXT -> {
                path.reset()
                path.moveTo(5f, 5f)
                path.lineTo(16f, 12f)
                path.lineTo(5f, 19f)
                path.close()
                c.drawPath(path, fill)
                rect.set(17.5f, 5f, 20f, 19f)
                c.drawRoundRect(rect, 1.2f, 1.2f, fill)
            }
            Ic.PREV -> {
                path.reset()
                path.moveTo(19f, 5f)
                path.lineTo(8f, 12f)
                path.lineTo(19f, 19f)
                path.close()
                c.drawPath(path, fill)
                rect.set(4f, 5f, 6.5f, 19f)
                c.drawRoundRect(rect, 1.2f, 1.2f, fill)
            }
            Ic.MUSIC -> {
                c.drawCircle(8.5f, 18f, 3.2f, fill)
                c.drawLine(11.7f, 18f, 11.7f, 5f, stroke)
                path.reset()
                path.moveTo(11.7f, 5f)
                path.cubicTo(14f, 8.5f, 19f, 7.5f, 18.5f, 12.5f)
                c.drawPath(path, stroke)
            }
            Ic.CAMERA -> {
                rect.set(3f, 7.5f, 21f, 20f)
                c.drawRoundRect(rect, 3.2f, 3.2f, stroke)
                path.reset()
                path.moveTo(8f, 7.5f)
                path.lineTo(9.6f, 4.5f)
                path.lineTo(14.4f, 4.5f)
                path.lineTo(16f, 7.5f)
                c.drawPath(path, stroke)
                c.drawCircle(12f, 13.7f, 3.6f, stroke)
                c.drawCircle(18f, 10.6f, 0.9f, fill)
            }
            Ic.APPS -> {
                for (r in 0..1) {
                    for (col in 0..1) {
                        val x = 4f + col * 10f
                        val y = 4f + r * 10f
                        rect.set(x, y, x + 6f, y + 6f)
                        c.drawRoundRect(rect, 2f, 2f, fill)
                    }
                }
            }
            Ic.BELL -> {
                path.reset()
                path.moveTo(5f, 17f)
                path.lineTo(7f, 17f)
                path.lineTo(7f, 11f)
                path.cubicTo(7f, 8f, 9.2f, 6f, 12f, 6f)
                path.cubicTo(14.8f, 6f, 17f, 8f, 17f, 11f)
                path.lineTo(17f, 17f)
                path.lineTo(19f, 17f)
                c.drawPath(path, stroke)
                rect.set(9.8f, 17.8f, 14.2f, 21.5f)
                c.drawArc(rect, 0f, 180f, false, stroke)
                c.drawLine(12f, 3.5f, 12f, 6f, stroke)
            }
            Ic.HEART -> {
                path.reset()
                path.moveTo(12f, 20f)
                path.cubicTo(4f, 14.5f, 3f, 9.5f, 6.5f, 6.8f)
                path.cubicTo(9f, 5f, 11.5f, 6.5f, 12f, 8.2f)
                path.cubicTo(12.5f, 6.5f, 15f, 5f, 17.5f, 6.8f)
                path.cubicTo(21f, 9.5f, 20f, 14.5f, 12f, 20f)
                path.close()
                c.drawPath(path, if (filled) fill else stroke)
            }
            Ic.BOLT -> {
                path.reset()
                path.moveTo(13f, 2.5f)
                path.lineTo(5.5f, 13f)
                path.lineTo(11f, 13f)
                path.lineTo(10f, 21.5f)
                path.lineTo(18.5f, 10.5f)
                path.lineTo(13f, 10.5f)
                path.close()
                c.drawPath(path, fill)
            }
            Ic.TIMER -> {
                c.drawCircle(12f, 13.5f, 7.5f, stroke)
                c.drawLine(12f, 13.5f, 12f, 9.5f, stroke)
                c.drawLine(10f, 3f, 14f, 3f, stroke)
            }
            Ic.FLIP -> {
                rect.set(4.5f, 4.5f, 19.5f, 19.5f)
                c.drawArc(rect, -60f, 240f, false, stroke)
                path.reset()
                path.moveTo(1.8f, 10.6f)
                path.lineTo(4.5f, 13.4f)
                path.lineTo(7.4f, 10.8f)
                c.drawPath(path, stroke)
            }
            Ic.MOON -> {
                path.reset()
                path.addCircle(12f, 12f, 8f, Path.Direction.CW)
                val cut = Path()
                cut.addCircle(16f, 9f, 7f, Path.Direction.CW)
                path.op(cut, Path.Op.DIFFERENCE)
                c.drawPath(path, fill)
            }
            Ic.GRID -> {
                for (i in 0..2) {
                    for (j in 0..2) {
                        c.drawCircle(6f + i * 6f, 6f + j * 6f, 1.7f, fill)
                    }
                }
            }
            Ic.CLOSE -> {
                c.drawLine(6f, 6f, 18f, 18f, stroke)
                c.drawLine(18f, 6f, 6f, 18f, stroke)
            }
            Ic.SEARCH -> {
                c.drawCircle(10.5f, 10.5f, 6f, stroke)
                c.drawLine(15f, 15f, 20f, 20f, stroke)
            }
            Ic.HOME -> {
                path.reset()
                path.moveTo(3.5f, 11f)
                path.lineTo(12f, 4f)
                path.lineTo(20.5f, 11f)
                c.drawPath(path, stroke)
                path.reset()
                path.moveTo(6f, 9.5f)
                path.lineTo(6f, 20f)
                path.lineTo(18f, 20f)
                path.lineTo(18f, 9.5f)
                c.drawPath(path, stroke)
            }
            Ic.BACK -> {
                path.reset()
                path.moveTo(15f, 5f)
                path.lineTo(8f, 12f)
                path.lineTo(15f, 19f)
                c.drawPath(path, stroke)
            }
            Ic.USER -> {
                c.drawCircle(12f, 8f, 4f, stroke)
                path.reset()
                path.moveTo(4f, 20f)
                path.cubicTo(4f, 15f, 8f, 14f, 12f, 14f)
                path.cubicTo(16f, 14f, 20f, 15f, 20f, 20f)
                c.drawPath(path, stroke)
            }
            Ic.RING -> {
                c.drawCircle(12f, 12f, 3f, fill)
                c.drawCircle(12f, 12f, 8f, stroke)
            }
            Ic.RATIO -> {
                rect.set(4f, 6f, 20f, 18f)
                c.drawRoundRect(rect, 3f, 3f, stroke)
            }
            Ic.DOWNLOAD -> {
                c.drawLine(12f, 4f, 12f, 15f, stroke)
                path.reset()
                path.moveTo(7f, 11f)
                path.lineTo(12f, 16f)
                path.lineTo(17f, 11f)
                c.drawPath(path, stroke)
                c.drawLine(5f, 20f, 19f, 20f, stroke)
            }
            Ic.CHECK -> {
                path.reset()
                path.moveTo(5f, 12.5f)
                path.lineTo(10f, 17.5f)
                path.lineTo(19f, 7f)
                c.drawPath(path, stroke)
            }
            Ic.LIST -> {
                for (i in 0..2) {
                    val y = 7f + i * 5f
                    c.drawCircle(5f, y, 1.4f, fill)
                    c.drawLine(9f, y, 20f, y, stroke)
                }
            }
            Ic.DROP -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.cubicTo(16f, 8f, 19f, 11f, 19f, 15f)
                path.cubicTo(19f, 18.9f, 15.9f, 21f, 12f, 21f)
                path.cubicTo(8.1f, 21f, 5f, 18.9f, 5f, 15f)
                path.cubicTo(5f, 11f, 8f, 8f, 12f, 3f)
                path.close()
                c.drawPath(path, fill)
            }
            Ic.FOOD -> {
                path.reset()
                path.moveTo(12f, 8f)
                path.cubicTo(9f, 6f, 4.5f, 8f, 5.5f, 13f)
                path.cubicTo(6.5f, 18f, 9f, 21f, 12f, 19.5f)
                path.cubicTo(15f, 21f, 17.5f, 18f, 18.5f, 13f)
                path.cubicTo(19.5f, 8f, 15f, 6f, 12f, 8f)
                path.close()
                c.drawPath(path, fill)
                path.reset()
                path.moveTo(12f, 8f)
                path.cubicTo(12f, 5f, 13f, 3.5f, 15.5f, 3f)
                path.cubicTo(15.5f, 5.5f, 14.5f, 7f, 12f, 8f)
                path.close()
                c.drawPath(path, fill)
            }
            Ic.MIC -> {
                rect.set(9f, 3f, 15f, 14f)
                c.drawRoundRect(rect, 3f, 3f, stroke)
                rect.set(6f, 8f, 18f, 19f)
                c.drawArc(rect, 0f, 180f, false, stroke)
                c.drawLine(12f, 19f, 12f, 22f, stroke)
                c.drawLine(9f, 22f, 15f, 22f, stroke)
            }
            Ic.SEND -> {
                path.reset()
                path.moveTo(4f, 4f)
                path.lineTo(21f, 12f)
                path.lineTo(4f, 20f)
                path.lineTo(7.5f, 12f)
                path.close()
                c.drawPath(path, fill)
            }
            Ic.TORCH -> {
                path.reset()
                path.moveTo(8f, 3f)
                path.lineTo(16f, 3f)
                path.lineTo(15f, 8f)
                path.lineTo(9f, 8f)
                path.close()
                c.drawPath(path, stroke)
                rect.set(9f, 8f, 15f, 21f)
                c.drawRoundRect(rect, 2f, 2f, stroke)
                c.drawCircle(12f, 13f, 1.3f, fill)
            }
            Ic.ROBOT -> {
                rect.set(5f, 7f, 19f, 19f)
                c.drawRoundRect(rect, 4f, 4f, stroke)
                c.drawCircle(9.5f, 13f, 1.4f, fill)
                c.drawCircle(14.5f, 13f, 1.4f, fill)
                c.drawLine(12f, 7f, 12f, 4f, stroke)
                c.drawCircle(12f, 3.2f, 1.2f, fill)
                c.drawLine(3f, 11f, 3f, 15f, stroke)
                c.drawLine(21f, 11f, 21f, 15f, stroke)
            }
            Ic.GEAR -> {
                c.drawCircle(12f, 12f, 3.2f, stroke)
                c.drawCircle(12f, 12f, 6.4f, stroke)
                for (k in 0 until 8) {
                    val a = k * Math.PI / 4
                    val x0 = (12 + 6.4 * Math.cos(a)).toFloat()
                    val y0 = (12 + 6.4 * Math.sin(a)).toFloat()
                    val x1 = (12 + 9.2 * Math.cos(a)).toFloat()
                    val y1 = (12 + 9.2 * Math.sin(a)).toFloat()
                    c.drawLine(x0, y0, x1, y1, stroke)
                }
            }
        }
        c.restore()
    }
}
