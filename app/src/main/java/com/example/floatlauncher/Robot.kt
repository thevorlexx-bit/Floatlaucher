package com.example.floatlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

enum class Mood { NETRAL, SENANG, SEDIH, MARAH, NGANTUK, HAUS, LAPAR, NGAMBEK, CINTA, TERKEJUT, BOSAN }

class RobotFace(ctx: Context, private val compact: Boolean) : View(ctx) {
    private companion object {
        val CYAN = Color.parseColor("#3CF0FF")
        val GREEN = Color.parseColor("#5CFFB5")
        val BLUE = Color.parseColor("#6FA8FF")
        val RED = Color.parseColor("#FF4D4D")
        val DIM = Color.parseColor("#2E8F99")
        val DIM2 = Color.parseColor("#5FA8B3")
        val PALE = Color.parseColor("#9BD7FF")
        val ORANGE = Color.parseColor("#FFB347")
        val PINK = Color.parseColor("#FF8FB8")
        val GRAY = Color.parseColor("#9AA8BC")
        val LOVE = Color.parseColor("#FF6FA5")
        val YELLOW = Color.parseColor("#FFE066")
    }

    private val dens = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    var talking = false
    var listening = false
    var thinking = false
    var showWave = false

    private var mood = Mood.NETRAL
    private var first = true

    // nilai target
    private var tEyeH = 1f
    private var tArc = 0f
    private var tLid = 0f
    private var tMouth = 0.25f
    private var tTongue = 0f
    private var tTear = 0f
    private var tHands = 0f
    private var tBlush = 0f
    private var tShake = 0f
    private var tColor = CYAN
    private var tHeart = 0f
    private var tCross = 0f
    private var tPuff = 0f
    private var tOoh = 0f
    private var tLookBias = 0f
    private var tEyeW = 1f

    // nilai sekarang
    private var eyeH = 1f
    private var arc = 0f
    private var lid = 0f
    private var mouth = 0.25f
    private var tongue = 0f
    private var tear = 0f
    private var hands = 0f
    private var blush = 0f
    private var shake = 0f
    private var color = CYAN
    private var heart = 0f
    private var cross = 0f
    private var puff = 0f
    private var ooh = 0f
    private var eyeWs = 1f
    private var mOpen = 0f

    // dinamika
    private var time = 0f
    private var last = 0L
    private var pop = 0f
    private var popV = 0f
    private var blinkWait = 2f
    private var blinkT = -1f
    private var blinkOpen = 1f
    private var look = 0f
    private var lookTarget = 0f
    private var lookWait = 1.5f
    private var gestT = 0f
    private var gestKind = 0

    // makan / minum
    private var itemKind = 0
    private var itemT = -1f
    private var chewT = -1f
    private var onEaten: (() -> Unit)? = null

    init {
        setMood(Mood.NETRAL)
    }

    private fun target(
        eyeH: Float, arc: Float, lid: Float, mouth: Float, tongue: Float,
        tear: Float, hands: Float, blush: Float, shake: Float, color: Int,
        heart: Float = 0f, cross: Float = 0f, puff: Float = 0f, ooh: Float = 0f,
        lookBias: Float = 0f, eyeW: Float = 1f
    ) {
        tEyeH = eyeH; tArc = arc; tLid = lid; tMouth = mouth; tTongue = tongue
        tTear = tear; tHands = hands; tBlush = blush; tShake = shake; tColor = color
        tHeart = heart; tCross = cross; tPuff = puff; tOoh = ooh; tLookBias = lookBias; tEyeW = eyeW
    }

    fun setMood(m: Mood) {
        if (!first && m == mood) return
        val init = first
        first = false
        mood = m
        when (m) {
            Mood.NETRAL -> target(1f, 0f, 0f, 0.25f, 0f, 0f, 0f, 0f, 0f, CYAN)
            Mood.SENANG -> target(1f, 1f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, GREEN)
            Mood.SEDIH -> target(0.85f, 0f, 0.85f, -1f, 0f, 1f, -1f, 0f, 0f, BLUE)
            Mood.MARAH -> target(0.8f, 0f, -0.95f, -0.7f, 0f, 0f, 0f, 0f, 1f, RED)
            Mood.NGANTUK -> target(0.14f, 0f, 0f, 0f, 0f, 0f, -0.3f, 0f, 0f, DIM)
            Mood.HAUS -> target(0.7f, 0f, 0.45f, -0.2f, 1f, 0f, -0.5f, 0f, 0f, PALE)
            Mood.LAPAR -> target(0.9f, 0f, 0.35f, -0.4f, 0f, 0f, -0.2f, 0f, 0f, ORANGE)
            Mood.NGAMBEK -> target(0.4f, 0f, 0.3f, -0.6f, 0f, 0f, 0f, 0.4f, 0f, GRAY,
                cross = 1f, puff = 1f, lookBias = -0.9f)
            Mood.CINTA -> target(1f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, LOVE, heart = 1f)
            Mood.TERKEJUT -> target(1.3f, 0f, 0f, 0f, 0f, 0f, 0.6f, 0f, 0.4f, YELLOW,
                ooh = 1f, eyeW = 1.2f)
            Mood.BOSAN -> target(0.5f, 0f, 0.25f, -0.1f, 0f, 0f, -0.2f, 0f, 0f, DIM2, lookBias = 0.6f)
        }
        if (init) {
            eyeH = tEyeH; arc = tArc; lid = tLid; mouth = tMouth; tongue = tTongue
            tear = tTear; hands = tHands; blush = tBlush; shake = tShake; color = tColor
            heart = tHeart; cross = tCross; puff = tPuff; ooh = tOoh; eyeWs = tEyeW
        } else {
            popV = 5f
        }
        invalidate()
    }

    /** 1 = mengangguk, 2 = menggeleng. */
    fun gesture(kind: Int) {
        gestKind = kind
        gestT = 1f
    }

    fun feed(kind: Int, cb: () -> Unit) {
        itemKind = kind
        itemT = 0f
        chewT = -1f
        onEaten = cb
        invalidate()
    }

    // =====================================================
    //  langkah animasi
    // =====================================================
    private fun ap(cur: Float, tgt: Float, k: Float, dt: Float) = cur + (tgt - cur) * (1f - exp(-k * dt))

    private fun mix(a: Int, b: Int, t: Float): Int {
        val r = Color.red(a) + ((Color.red(b) - Color.red(a)) * t).toInt()
        val g = Color.green(a) + ((Color.green(b) - Color.green(a)) * t).toInt()
        val bl = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), bl.coerceIn(0, 255))
    }

    private fun step(dt: Float) {
        time += dt
        eyeH = ap(eyeH, tEyeH, 14f, dt)
        arc = ap(arc, tArc, 14f, dt)
        lid = ap(lid, tLid, 14f, dt)
        mouth = ap(mouth, tMouth, 12f, dt)
        tongue = ap(tongue, tTongue, 10f, dt)
        tear = ap(tear, tTear, 8f, dt)
        hands = ap(hands, tHands, 9f, dt)
        blush = ap(blush, tBlush, 8f, dt)
        shake = ap(shake, tShake, 10f, dt)
        heart = ap(heart, tHeart, 12f, dt)
        cross = ap(cross, tCross, 10f, dt)
        puff = ap(puff, tPuff, 10f, dt)
        ooh = ap(ooh, tOoh, 14f, dt)
        eyeWs = ap(eyeWs, tEyeW, 12f, dt)
        color = mix(color, tColor, 1f - exp(-10f * dt))
        popV += (-260f * pop - 16f * popV) * dt
        pop += popV * dt
        if (gestT > 0f) gestT = maxOf(0f, gestT - dt)

        // kedip
        blinkWait -= dt
        if (blinkWait <= 0f && blinkT < 0f) blinkT = 0f
        if (blinkT >= 0f) {
            blinkT += dt
            val k = blinkT / 0.18f
            if (k >= 1f) {
                blinkT = -1f
                blinkWait = 2.2f + Math.random().toFloat() * 3f
                blinkOpen = 1f
            } else {
                blinkOpen = abs(2f * k - 1f)
            }
        }

        // melirik
        lookWait -= dt
        if (lookWait <= 0f) {
            lookTarget = (Math.random().toFloat() - 0.5f) * 0.7f
            lookWait = 1.4f + Math.random().toFloat() * 2.4f
        }
        val base = if (thinking) sin(time * 3f) * 0.7f else if (talking) lookTarget * 0.3f else lookTarget
        look = ap(look, base + tLookBias, 5f, dt)

        // makan / minum
        var chewOpen = 0f
        if (itemKind != 0) {
            if (itemT in 0f..0.999f) {
                itemT += dt / 0.75f
                chewOpen = if (itemT > 0.55f) 0.9f else 0f
                if (itemT >= 1f) {
                    itemT = 1f
                    chewT = 0f
                }
            } else if (chewT >= 0f) {
                chewT += dt
                chewOpen = 0.35f + 0.65f * abs(sin(time * 16f))
                if (chewT >= 1.3f) {
                    itemKind = 0
                    itemT = -1f
                    chewT = -1f
                    val cb = onEaten
                    onEaten = null
                    cb?.invoke()
                }
            }
        }
        val talk = if (talking) 0.3f + 0.7f * abs(sin(time * 15f)) else 0f
        val yawn = if (mood == Mood.BOSAN) maxOf(0f, sin(time * 1.1f)) * 0.8f else 0f
        mOpen = ap(mOpen, maxOf(maxOf(talk, chewOpen), maxOf(ooh * 0.75f, yawn)), 20f, dt)
    }

    // =====================================================
    //  gambar
    // =====================================================
    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        last = now
        step(dt)
        val w = width.toFloat()
        val h = height.toFloat()
        if (compact) drawCompact(c, w, h) else drawFull(c, w, h)
        if (isShown) {
            if (compact && !talking && !listening && itemKind == 0) postInvalidateDelayed(26)
            else postInvalidateOnAnimation()
        }
    }

    private fun drawHeart(c: Canvas, cx: Float, cy: Float, s: Float, alpha: Int) {
        path.reset()
        path.moveTo(cx, cy + s * 0.55f)
        path.cubicTo(cx - s * 1.25f, cy - s * 0.1f, cx - s * 0.75f, cy - s * 0.95f, cx, cy - s * 0.4f)
        path.cubicTo(cx + s * 0.75f, cy - s * 0.95f, cx + s * 1.25f, cy - s * 0.1f, cx, cy + s * 0.55f)
        path.close()
        p.style = Paint.Style.FILL
        p.color = color
        p.alpha = alpha
        c.drawPath(path, p)
    }

    private fun drawEye(c: Canvas, cx: Float, cy: Float, ew0: Float, eh: Float, left: Boolean) {
        val ew = ew0 * eyeWs
        val open = (eyeH * blinkOpen).coerceAtLeast(0.06f)
        val h = eh * open
        val rad = ew * 0.5f
        val g = (if (compact) 3f else 6f) * dens
        if (arc < 0.6f && heart < 0.95f) {
            val k = (1f - arc) * (1f - heart)
            c.save()
            val top = cy - h / 2f
            val bot = cy + h / 2f
            val outerCut = top + maxOf(0f, lid) * h * 0.65f
            val innerCut = top + maxOf(0f, -lid) * h * 0.65f
            val lx = cx - ew / 2f - g
            val rx = cx + ew / 2f + g
            path.reset()
            if (left) {
                path.moveTo(lx, outerCut)
                path.lineTo(rx, innerCut)
            } else {
                path.moveTo(lx, innerCut)
                path.lineTo(rx, outerCut)
            }
            path.lineTo(rx, bot + g)
            path.lineTo(lx, bot + g)
            path.close()
            c.clipPath(path)
            p.style = Paint.Style.FILL
            p.color = color
            p.alpha = (30 * k).toInt()
            rect.set(cx - ew / 2f - g, top - g, cx + ew / 2f + g, bot + g)
            c.drawRoundRect(rect, rad + g, rad + g, p)
            p.alpha = (80 * k).toInt()
            rect.set(cx - ew / 2f - g / 2f, top - g / 2f, cx + ew / 2f + g / 2f, bot + g / 2f)
            c.drawRoundRect(rect, rad + g / 2f, rad + g / 2f, p)
            p.alpha = (255 * k).toInt()
            rect.set(cx - ew / 2f, top, cx + ew / 2f, bot)
            c.drawRoundRect(rect, rad, rad, p)
            c.restore()
        }
        if (arc > 0.05f) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = ew * 0.34f
            p.color = color
            p.alpha = (255 * arc).toInt()
            rect.set(cx - ew * 0.6f, cy - eh * 0.2f, cx + ew * 0.6f, cy + eh * 0.5f)
            c.drawArc(rect, 200f, 140f, false, p)
            p.style = Paint.Style.FILL
        }
        if (heart > 0.05f) {
            drawHeart(c, cx, cy, ew * 0.75f * (1f + 0.08f * sin(time * 8f)), (255 * heart).toInt())
        }
    }

    private fun drawWave(c: Canvas, x: Float, cy: Float, h: Float) {
        p.style = Paint.Style.FILL
        p.color = color
        p.alpha = 255
        val bw = h * 0.11f
        val gap = bw * 0.7f
        val total = 4 * bw + 3 * gap
        var sx = x - total / 2f
        for (i in 0 until 4) {
            val bh = h * (0.18f + 0.5f * abs(sin(time * 7f + i * 1.1f)))
            rect.set(sx, cy - bh / 2f, sx + bw, cy + bh / 2f)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, p)
            sx += bw + gap
        }
    }

    private fun drawCompact(c: Canvas, w: Float, h: Float) {
        val ew = h * 0.30f
        val eh = h * (if (listening) 0.66f else 0.56f)
        val ex = w * 0.30f
        val cx = w / 2f
        val cy = h / 2f
        val s = 1f + pop * 0.1f
        c.save()
        c.scale(s, s, cx, cy)
        drawEye(c, cx - ex + look * ew, cy, ew, eh, true)
        if (showWave) drawWave(c, cx + ex, cy, h) else drawEye(c, cx + ex + look * ew, cy, ew, eh, false)
        c.restore()
    }

    private fun drop(c: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r * 1.5f)
        path.lineTo(x + r * 0.9f, y - r * 0.1f)
        path.lineTo(x - r * 0.9f, y - r * 0.1f)
        path.close()
        c.drawPath(path, p)
        c.drawCircle(x, y + r * 0.2f, r, p)
    }

    private fun drawItem(c: Canvas, x: Float, y: Float, r: Float, kind: Int) {
        p.style = Paint.Style.FILL
        p.alpha = 255
        if (kind == 1) {
            p.color = Color.parseColor("#FF4D4D")
            c.drawCircle(x, y, r, p)
            p.color = Color.parseColor("#5CD65C")
            rect.set(x, y - r * 1.5f, x + r * 0.9f, y - r * 0.8f)
            c.drawOval(rect, p)
        } else {
            p.color = Color.parseColor("#5AB8FF")
            drop(c, x, y, r)
        }
    }

    private fun drawFull(c: Canvas, w: Float, h: Float) {
        val cx = w / 2f
        val happy = mood == Mood.SENANG || mood == Mood.CINTA
        val bob = sin(time * 2f) * h * 0.012f + (if (happy) -abs(sin(time * 6f)) * h * 0.03f else 0f)
        val shakeX = if (shake > 0.05f) sin(time * 40f) * h * 0.02f * shake else 0f
        val gx = if (gestKind == 2 && gestT > 0f) sin((1f - gestT) * 22f) * h * 0.07f * gestT else 0f
        val gy = if (gestKind == 1 && gestT > 0f) sin((1f - gestT) * 20f) * h * 0.05f * gestT else 0f
        val tilt = when (mood) {
            Mood.SEDIH -> 3f
            Mood.NGAMBEK -> -4f
            Mood.MARAH -> sin(time * 30f) * 1.5f * shake
            else -> sin(time * 1.2f) * 1.2f
        }
        c.save()
        c.translate(shakeX + gx, bob + gy)
        c.rotate(tilt, cx, h * 0.5f)
        val s = 1f + pop * 0.08f
        c.scale(s, s, cx, h * 0.5f)

        // layar kepala
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * dens
        p.color = color
        p.alpha = 45
        rect.set(w * 0.16f, h * 0.10f, w * 0.84f, h * 0.90f)
        c.drawRoundRect(rect, h * 0.22f, h * 0.22f, p)
        // antena
        p.alpha = 90
        c.drawLine(cx, h * 0.10f, cx, h * 0.03f, p)
        p.style = Paint.Style.FILL
        p.alpha = (140 + 115 * sin(time * 3f)).toInt().coerceIn(0, 255)
        c.drawCircle(cx, h * 0.03f, 3.2f * dens, p)

        // mata
        val ew = h * 0.22f
        val eh = h * 0.36f
        val ex = w * 0.28f
        val ey = h * 0.40f
        drawEye(c, cx - ex + look * ew * 0.5f, ey, ew, eh, true)
        drawEye(c, cx + ex + look * ew * 0.5f, ey, ew, eh, false)

        // pipi merona
        if (blush > 0.05f) {
            p.style = Paint.Style.FILL
            p.color = PINK
            p.alpha = (110 * blush).toInt()
            rect.set(cx - ex * 1.35f, ey + eh * 0.55f, cx - ex * 0.75f, ey + eh * 0.85f)
            c.drawOval(rect, p)
            rect.set(cx + ex * 0.75f, ey + eh * 0.55f, cx + ex * 1.35f, ey + eh * 0.85f)
            c.drawOval(rect, p)
        }
        // pipi menggembung (ngambek)
        if (puff > 0.05f) {
            p.style = Paint.Style.FILL
            p.color = color
            p.alpha = (70 * puff).toInt()
            c.drawCircle(cx - ex * 1.15f, ey + eh * 0.7f, h * 0.075f * puff, p)
            c.drawCircle(cx + ex * 1.15f, ey + eh * 0.7f, h * 0.075f * puff, p)
        }

        // mulut
        val my = h * 0.70f
        val mw = h * 0.30f
        val curve = mouth * h * 0.07f
        val openH = mOpen * h * 0.14f
        p.color = color
        p.alpha = 255
        if (openH > 1.5f) {
            p.style = Paint.Style.FILL
            rect.set(cx - mw * 0.32f, my - openH * 0.4f, cx + mw * 0.32f, my + openH * 0.7f)
            c.drawOval(rect, p)
        } else {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 2.6f * dens
            path.reset()
            path.moveTo(cx - mw / 2f, my)
            path.quadTo(cx, my + curve * 2f, cx + mw / 2f, my)
            c.drawPath(path, p)
        }
        if (tongue > 0.05f) {
            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#FF7AA8")
            p.alpha = 255
            val tl = h * 0.12f * tongue + sin(time * 8f) * h * 0.01f
            rect.set(cx - mw * 0.12f, my, cx + mw * 0.12f, my + tl)
            c.drawRoundRect(rect, mw * 0.12f, mw * 0.12f, p)
        }

        // air mata / keringat
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#6FC3FF")
        if (tear > 0.05f) {
            val f = (time * 0.6f) % 1f
            p.alpha = (230 * tear * (1f - f)).toInt()
            drop(c, cx - ex, ey + eh * 0.5f + f * h * 0.3f, h * 0.025f)
        }
        if (tongue > 0.5f) {
            val f = (time * 0.5f) % 1f
            p.alpha = (200 * (1f - f)).toInt()
            drop(c, w * 0.80f, h * 0.26f + f * h * 0.2f, h * 0.02f)
        }
        if (mood == Mood.NGANTUK) {
            val f = (time * 0.4f) % 1f
            p.color = color
            p.alpha = (220 * (1f - f)).toInt()
            p.textSize = h * 0.16f
            c.drawText("z", w * 0.76f + f * w * 0.06f, h * 0.32f - f * h * 0.2f, p)
        }
        if (mood == Mood.NGAMBEK) {
            p.color = color
            p.alpha = 230
            p.textSize = h * 0.13f
            c.drawText("hmph!", w * 0.70f, h * 0.20f + sin(time * 3f) * h * 0.01f, p)
        }
        if (thinking) {
            p.color = color
            for (i in 0 until 3) {
                p.alpha = 255
                c.drawCircle(w * 0.70f + i * h * 0.07f, h * 0.10f + sin(time * 6f + i) * h * 0.02f, h * 0.02f, p)
            }
        }
        // tanda marah
        if (mood == Mood.MARAH) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.4f * dens
            p.strokeCap = Paint.Cap.ROUND
            p.color = RED
            p.alpha = 210
            val ax = w * 0.80f
            val ay = h * 0.18f
            val r = h * 0.045f
            c.drawLine(ax - r, ay - r * 0.35f, ax + r, ay - r * 0.35f, p)
            c.drawLine(ax - r, ay + r * 0.35f, ax + r, ay + r * 0.35f, p)
            c.drawLine(ax - r * 0.35f, ay - r, ax - r * 0.35f, ay + r, p)
            c.drawLine(ax + r * 0.35f, ay - r, ax + r * 0.35f, ay + r, p)
        }

        // tangan
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f * dens
        p.strokeCap = Paint.Cap.ROUND
        p.color = color
        if (cross < 0.5f) {
            val hy = h * 0.90f - hands * h * 0.32f
            val hx = if (shake > 0.05f) sin(time * 35f) * h * 0.02f else 0f
            p.alpha = 160
            c.drawLine(w * 0.14f, h * 0.99f, w * 0.08f + hx, hy, p)
            c.drawLine(w * 0.86f, h * 0.99f, w * 0.92f - hx, hy, p)
            p.style = Paint.Style.FILL
            p.alpha = 220
            c.drawCircle(w * 0.08f + hx, hy, h * 0.05f, p)
            c.drawCircle(w * 0.92f - hx, hy, h * 0.05f, p)
        }
        if (cross > 0.05f) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.2f * dens
            p.alpha = (200 * cross).toInt()
            c.drawLine(w * 0.30f, h * 0.97f, w * 0.70f, h * 0.84f, p)
            c.drawLine(w * 0.70f, h * 0.97f, w * 0.30f, h * 0.84f, p)
        }

        // cincin mendengarkan
        if (listening) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * dens
            p.color = color
            val f = (time * 1.2f) % 1f
            p.alpha = (160 * (1f - f)).toInt()
            c.drawCircle(cx, h * 0.5f, h * (0.35f + 0.3f * f), p)
        }

        // makanan / minuman terbang
        if (itemKind != 0 && itemT in 0f..1f) {
            val y = -h * 0.1f + (my - h * 0.02f + h * 0.1f) * itemT
            drawItem(c, cx, y, h * 0.075f * (1f - 0.5f * itemT), itemKind)
        }
        c.restore()
    }
}
