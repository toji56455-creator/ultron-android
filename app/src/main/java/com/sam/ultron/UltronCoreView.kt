package com.sam.ultron

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

class UltronCoreView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class CoreState { STANDBY, LISTENING, THINKING, SPEAKING }
    var state: CoreState = CoreState.STANDBY

    private var angleY = 0f
    private var angleX = 0f
    private var pulsePhase = 0f

    private val neonRed = Color.parseColor("#FF1E3C")
    private val neonBlue = Color.parseColor("#00E5FF")
    private val deepCrimson = Color.parseColor("#660014")

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // 3D Icosahedron vertices
    private val phi = (1.0 + sqrt(5.0)) / 2.0
    private val rawVerts = arrayOf(
        floatArrayOf(-1f, phi.toFloat(), 0f), floatArrayOf(1f, phi.toFloat(), 0f),
        floatArrayOf(-1f, -phi.toFloat(), 0f), floatArrayOf(1f, -phi.toFloat(), 0f),
        floatArrayOf(0f, -1f, phi.toFloat()), floatArrayOf(0f, 1f, phi.toFloat()),
        floatArrayOf(0f, -1f, -phi.toFloat()), floatArrayOf(0f, 1f, -phi.toFloat()),
        floatArrayOf(phi.toFloat(), 0f, -1f), floatArrayOf(phi.toFloat(), 0f, 1f),
        floatArrayOf(-phi.toFloat(), 0f, -1f), floatArrayOf(-phi.toFloat(), 0f, 1f)
    )

    private val edges = arrayOf(
        intArrayOf(0, 11), intArrayOf(0, 5), intArrayOf(0, 1), intArrayOf(0, 7), intArrayOf(0, 10),
        intArrayOf(1, 5), intArrayOf(5, 11), intArrayOf(11, 10), intArrayOf(10, 7), intArrayOf(7, 1),
        intArrayOf(3, 9), intArrayOf(3, 4), intArrayOf(3, 2), intArrayOf(3, 6), intArrayOf(3, 8),
        intArrayOf(4, 9), intArrayOf(2, 4), intArrayOf(6, 2), intArrayOf(8, 6), intArrayOf(9, 8),
        intArrayOf(1, 9), intArrayOf(5, 4), intArrayOf(11, 2), intArrayOf(10, 6), intArrayOf(7, 8),
        intArrayOf(9, 5), intArrayOf(4, 11), intArrayOf(2, 10), intArrayOf(6, 7), intArrayOf(8, 1)
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = min(cx, cy) * 0.44f

        val speedMult = when (state) {
            CoreState.STANDBY -> 1.0f
            CoreState.LISTENING -> 2.4f
            CoreState.THINKING -> 4.2f
            CoreState.SPEAKING -> 3.0f
        }
        angleY += 0.018f * speedMult
        angleX += 0.011f * speedMult
        pulsePhase += 0.08f * speedMult

        val primaryColor = if (state == CoreState.LISTENING) neonBlue else neonRed
        val secondaryColor = if (state == CoreState.LISTENING) neonRed else neonBlue
        val pulse = sin(pulsePhase) * (if (state == CoreState.SPEAKING) 14f else 6f)

        // 1. Central radial energy glow
        val shader = RadialGradient(
            cx, cy, baseRadius * 1.45f + pulse,
            intArrayOf(primaryColor, deepCrimson, Color.TRANSPARENT),
            floatArrayOf(0.05f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        glowPaint.shader = shader
        glowPaint.alpha = if (state == CoreState.SPEAKING) 210 else 135
        canvas.drawCircle(cx, cy, baseRadius * 1.45f + pulse, glowPaint)

        // 2. Outer Neon Blue & Red Orbital HUD Rings
        linePaint.color = secondaryColor
        linePaint.alpha = 160
        linePaint.strokeWidth = 3f
        val ringR1 = baseRadius * 1.32f + pulse * 0.5f
        val arcStart1 = (angleY * 180f / PI.toFloat()) % 360f
        canvas.drawArc(cx - ringR1, cy - ringR1, cx + ringR1, cy + ringR1, arcStart1, 110f, false, linePaint)
        canvas.drawArc(cx - ringR1, cy - ringR1, cx + ringR1, cy + ringR1, arcStart1 + 180f, 110f, false, linePaint)

        linePaint.color = primaryColor
        linePaint.alpha = 200
        linePaint.strokeWidth = 4f
        val ringR2 = baseRadius * 1.15f - pulse * 0.3f
        val arcStart2 = (-angleY * 240f / PI.toFloat()) % 360f
        canvas.drawArc(cx - ringR2, cy - ringR2, cx + ringR2, cy + ringR2, arcStart2, 75f, false, linePaint)
        canvas.drawArc(cx - ringR2, cy - ringR2, cx + ringR2, cy + ringR2, arcStart2 + 120f, 75f, false, linePaint)
        canvas.drawArc(cx - ringR2, cy - ringR2, cx + ringR2, cy + ringR2, arcStart2 + 240f, 75f, false, linePaint)

        // 3. Project 3D Icosahedron Vertices
        val projected = Array(rawVerts.size) { FloatArray(3) }
        val scale = (baseRadius * 0.52f) + pulse * 0.4f
        val cosY = cos(angleY); val sinY = sin(angleY)
        val cosX = cos(angleX); val sinX = sin(angleX)

        for (i in rawVerts.indices) {
            val x0 = rawVerts[i][0]
            val y0 = rawVerts[i][1]
            val z0 = rawVerts[i][2]

            val x1 = x0 * cosY - z0 * sinY
            val z1 = z0 * cosY + x0 * sinY
            val y2 = y0 * cosX - z1 * sinX
            val z2 = z1 * cosX + y0 * sinX

            val fov = 4.2f / (4.2f + z2)
            projected[i][0] = cx + x1 * scale * fov
            projected[i][1] = cy + y2 * scale * fov
            projected[i][2] = z2
        }

        // 4. Draw 3D Wireframe Edges with depth shading
        for (edge in edges) {
            val a = projected[edge[0]]
            val b = projected[edge[1]]
            val avgZ = (a[2] + b[2]) / 2f
            linePaint.color = if (avgZ < 0f) primaryColor else secondaryColor
            linePaint.alpha = if (avgZ < 0f) 245 else 110
            linePaint.strokeWidth = if (avgZ < 0f) 4.5f else 2.2f
            canvas.drawLine(a[0], a[1], b[0], b[1], linePaint)
        }

        // 5. Draw Glowing Neural Nodes
        glowPaint.shader = null
        for (p in projected) {
            glowPaint.color = if (p[2] < 0f) Color.WHITE else secondaryColor
            glowPaint.alpha = if (p[2] < 0f) 240 else 130
            canvas.drawCircle(p[0], p[1], if (p[2] < 0f) 5.5f else 3f, glowPaint)
        }

        postInvalidateOnAnimation()
    }
}
