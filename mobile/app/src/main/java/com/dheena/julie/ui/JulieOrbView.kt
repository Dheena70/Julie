package com.dheena.julie.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

class JulieOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

    private var mode: Mode = Mode.IDLE
    private var voiceLevel: Float = 0f
    private var phase: Float = 0f

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setMode(newMode: Mode) {
        mode = newMode
        invalidate()
    }

    fun setVoiceRms(rmsdB: Float) {
        val clamped = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        voiceLevel = clamped
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = (minOf(width, height) / 2f) * 0.88f
        if (maxR <= 0f) return

        phase += when (mode) {
            Mode.IDLE -> 0.03f
            Mode.LISTENING -> 0.11f
            Mode.THINKING -> 0.16f
            Mode.SPEAKING -> 0.14f
        }

        val pulse = 0.5f + 0.5f * sin(phase.toDouble()).toFloat()
        val energy = when (mode) {
            Mode.IDLE -> 0.08f * pulse
            Mode.LISTENING -> 0.12f + 0.25f * voiceLevel + 0.06f * pulse
            Mode.THINKING -> 0.16f * pulse
            Mode.SPEAKING -> 0.22f * pulse
        }

        val accent = when (mode) {
            Mode.IDLE -> Color.parseColor("#00E5FF")
            Mode.LISTENING -> Color.parseColor("#18FFFF")
            Mode.THINKING -> Color.parseColor("#FFB300")
            Mode.SPEAKING -> Color.parseColor("#40C4FF")
        }

        val outerR = maxR * (0.72f + energy * 0.28f)
        glowPaint.shader = RadialGradient(
            cx, cy, outerR,
            intArrayOf(Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)), Color.TRANSPARENT),
            floatArrayOf(0.25f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerR, glowPaint)

        ringPaint.color = accent
        ringPaint.alpha = 210
        val ringR = maxR * (0.48f + energy * 0.18f)
        canvas.drawCircle(cx, cy, ringR, ringPaint)

        ringPaint.alpha = 110
        ringPaint.strokeWidth = 3f
        canvas.drawCircle(cx, cy, maxR * (0.62f + energy * 0.12f), ringPaint)
        ringPaint.strokeWidth = 6f

        val coreR = maxR * (0.30f + energy * 0.10f)
        corePaint.shader = RadialGradient(
            cx, cy, coreR,
            intArrayOf(Color.WHITE, accent, Color.parseColor("#041926")),
            floatArrayOf(0.0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, corePaint)

        postInvalidateOnAnimation()
    }
}
