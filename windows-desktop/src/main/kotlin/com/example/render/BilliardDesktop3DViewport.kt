package com.example.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.data.BallThemeItem
import com.example.data.CueStickItem
import com.example.data.TableThemeItem
import com.example.game.AimGuideResult
import com.example.game.BallState
import com.example.game.BilliardConstants
import com.example.game.GamePhase
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BilliardDesktop3DViewport(
    modifier: Modifier = Modifier,
    balls: List<BallState>,
    renderVersion: Long,
    gamePhase: GamePhase,
    aimAngleRad: Float,
    cuePullback: Float,
    showCueStick: Boolean,
    aimGuide: AimGuideResult?,
    topDownMode: Boolean,
    ballTheme: BallThemeItem,
    cueStick: CueStickItem,
    tableTheme: TableThemeItem,
    canInteract: Boolean,
    onAimDelta: (Float) -> Unit,
    onPlaceCueBall: (Float, Float) -> Unit
) {
    val renderer = remember { Desktop3DBilliardRenderer() }
    var cameraTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(ballTheme) {
        renderer.updateBallTextures(ballTheme)
    }

    // Smooth 60Hz camera interpolation loop
    LaunchedEffect(Unit) {
        var lastNs = System.nanoTime()
        while (true) {
            withFrameNanos { nowNs ->
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                lastNs = nowNs
                val changed = renderer.stepCamera(dt, balls, gamePhase, aimAngleRad, topDownMode)
                if (changed) {
                    cameraTick++
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onPointerEvent(PointerEventType.Scroll) { event ->
                if (canInteract && gamePhase == GamePhase.AIMING) {
                    val scrollDelta = event.changes.firstOrNull()?.scrollDelta ?: Offset.Zero
                    if (scrollDelta.y != 0f) {
                        onAimDelta(scrollDelta.y * 0.035f)
                    }
                }
            }
            .pointerInput(canInteract, gamePhase, onAimDelta, onPlaceCueBall) {
                detectDragGestures(
                    onDragStart = { pos ->
                        if (!canInteract) return@detectDragGestures
                        if (gamePhase == GamePhase.BALL_IN_HAND) {
                            renderer.screenToTableXZ(pos.x, pos.y)?.let { (wx, wz) ->
                                onPlaceCueBall(wx, wz)
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (!canInteract) return@detectDragGestures
                        change.consume()
                        if (gamePhase == GamePhase.BALL_IN_HAND) {
                            renderer.screenToTableXZ(change.position.x, change.position.y)?.let { (wx, wz) ->
                                onPlaceCueBall(wx, wz)
                            }
                        } else if (gamePhase == GamePhase.AIMING) {
                            val delta = (dragAmount.x * 0.0036f) + (dragAmount.y * 0.0010f)
                            onAimDelta(delta)
                        }
                    }
                )
            }
    ) {
        // Subscribe to dynamic state changes so Compose redraws smoothly
        @Suppress("UNUSED_EXPRESSION")
        renderVersion
        @Suppress("UNUSED_EXPRESSION")
        cameraTick

        renderer.render(
            scope = this,
            balls = balls,
            gamePhase = gamePhase,
            aimAngleRad = aimAngleRad,
            cuePullback = cuePullback,
            showCueStick = showCueStick,
            aimGuide = aimGuide,
            topDownMode = topDownMode,
            cueStick = cueStick,
            tableTheme = tableTheme
        )
    }
}

private class Desktop3DBilliardRenderer {

    private var camX = -1.18f
    private var camY = 0.56f
    private var camZ = 0.22f
    private var lookX = 0.2f
    private var lookY = 0f
    private var lookZ = 0f
    private var upX = 0f
    private var upY = 1f
    private var upZ = 0f

    private var camRightX = 0f
    private var camRightY = 0f
    private var camRightZ = 1f
    private var camUpX = 0f
    private var camUpY = 1f
    private var camUpZ = 0f
    private var camFwdX = 1f
    private var camFwdY = 0f
    private var camFwdZ = 0f

    private var viewWidth = 1280f
    private var viewHeight = 720f
    private var aspectRatio = 1.777f

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val invVpMatrix = FloatArray(16)

    // Precomputed 256x128 ARGB equirectangular textures for all 16 balls
    private val ballTexW = 256
    private val ballTexH = 128
    private var ballTextures = Array(16) { IntArray(ballTexW * ballTexH) }
    private var currentBallThemeId: String? = null

    // Reusable ARGB BufferedImages for per-ball 3D sphere shading (one per ball ID 0..15)
    private val maxSprite = 180
    private val ballImages = arrayOfNulls<BufferedImage>(16)

    init {
        updateBallTextures(com.example.data.ShopCatalog.ballThemes.first())
    }

    fun updateBallTextures(theme: BallThemeItem) {
        if (currentBallThemeId == theme.id) return
        currentBallThemeId = theme.id
        for (id in 0..15) {
            ballTextures[id] = buildBallEquirectangularTexture(id, theme)
        }
    }

    private fun buildBallEquirectangularTexture(id: Int, theme: BallThemeItem): IntArray {
        val img = BufferedImage(ballTexW, ballTexH, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        fun awtColor(argb: Int): java.awt.Color = java.awt.Color(
            (argb ushr 16) and 0xFF,
            (argb ushr 8) and 0xFF,
            argb and 0xFF,
            255
        )

        if (id == 0) {
            g.color = awtColor(theme.cueBallHex)
            g.fillRect(0, 0, ballTexW, ballTexH)
            g.color = java.awt.Color(0xD9, 0x26, 0x26)
            g.fillOval((ballTexW * 0.25f - 6).toInt(), (ballTexH * 0.5f - 6).toInt(), 12, 12)
            g.fillOval((ballTexW * 0.75f - 6).toInt(), (ballTexH * 0.5f - 6).toInt(), 12, 12)
            g.dispose()
            return img.getRGB(0, 0, ballTexW, ballTexH, null, 0, ballTexW)
        }

        val ballColor = when (id) {
            8 -> theme.eightBallHex
            in 1..7 -> theme.groupColorsHex[(id - 1) % theme.groupColorsHex.size]
            else -> theme.groupColorsHex[(id - 9) % theme.groupColorsHex.size]
        }

        if (id in 9..15) {
            g.color = awtColor(theme.cueBallHex)
            g.fillRect(0, 0, ballTexW, ballTexH)
            g.color = awtColor(ballColor)
            val bandTop = (ballTexH * 0.24f).toInt()
            val bandH = (ballTexH * 0.52f).toInt()
            g.fillRect(0, bandTop, ballTexW, bandH)
        } else {
            g.color = awtColor(ballColor)
            g.fillRect(0, 0, ballTexW, ballTexH)
        }

        val label = id.toString()
        g.font = Font("SansSerif", Font.BOLD, 22)
        val fm = g.fontMetrics
        val textW = fm.stringWidth(label)
        val textH = fm.ascent - fm.descent

        for (uCenter in floatArrayOf(0.25f, 0.75f)) {
            val cx = (ballTexW * uCenter).toInt()
            val cy = (ballTexH * 0.5f).toInt()
            val rad = 19
            g.color = java.awt.Color(0xFD, 0xFB, 0xF5)
            g.fillOval(cx - rad, cy - rad, rad * 2, rad * 2)
            g.color = java.awt.Color(0x11, 0x11, 0x11)
            g.drawString(label, cx - textW / 2, cy + textH / 2)
        }

        g.dispose()
        return img.getRGB(0, 0, ballTexW, ballTexH, null, 0, ballTexW)
    }

    fun stepCamera(
        dt: Float,
        balls: List<BallState>,
        gamePhase: GamePhase,
        aimAngleRad: Float,
        topDownMode: Boolean
    ): Boolean {
        val cue = balls.firstOrNull()
        val targetCamX: Float
        val targetCamY: Float
        val targetCamZ: Float
        val targetLookX: Float
        val targetLookY: Float
        val targetLookZ: Float
        var tUpX = 0f
        var tUpY = 1f
        var tUpZ = 0f

        if (topDownMode || gamePhase == GamePhase.BALL_IN_HAND) {
            targetLookX = 0f
            targetLookY = 0f
            targetLookZ = 0f
            targetCamX = 0f
            targetCamY = 1.98f
            targetCamZ = 0.06f
            tUpX = 0f
            tUpY = 0f
            tUpZ = -1f
        } else if (gamePhase == GamePhase.SIMULATING || cue == null || cue.pocketed) {
            targetCamX = 0f
            targetCamY = 1.38f
            targetCamZ = 1.44f
            targetLookX = 0f
            targetLookY = -0.02f
            targetLookZ = 0f
        } else {
            val distBehind = 0.78f
            val camHeight = 0.36f
            targetCamX = (cue.x - cos(aimAngleRad) * distBehind).coerceIn(-2.25f, 2.25f)
            targetCamZ = (cue.z - sin(aimAngleRad) * distBehind).coerceIn(-1.55f, 1.55f)
            targetCamY = camHeight

            targetLookX = cue.x + cos(aimAngleRad) * 0.62f
            targetLookY = 0.015f
            targetLookZ = cue.z + sin(aimAngleRad) * 0.62f
        }

        val lerp = (dt * 7.2f).coerceIn(0.05f, 0.35f)
        val dx = targetCamX - camX
        val dy = targetCamY - camY
        val dz = targetCamZ - camZ
        val ldx = targetLookX - lookX
        val ldy = targetLookY - lookY
        val ldz = targetLookZ - lookZ

        camX += dx * lerp
        camY += dy * lerp
        camZ += dz * lerp
        lookX += ldx * lerp
        lookY += ldy * lerp
        lookZ += ldz * lerp

        upX += (tUpX - upX) * lerp * 1.5f
        upY += (tUpY - upY) * lerp * 1.5f
        upZ += (tUpZ - upZ) * lerp * 1.5f
        val uLen = sqrt(upX * upX + upY * upY + upZ * upZ).coerceAtLeast(0.001f)
        upX /= uLen; upY /= uLen; upZ /= uLen

        return (abs(dx) + abs(dy) + abs(dz) + abs(ldx) + abs(ldy) + abs(ldz)) > 0.0004f
    }

    fun screenToTableXZ(screenX: Float, screenY: Float): Pair<Float, Float>? {
        if (viewWidth <= 1f || viewHeight <= 1f) return null
        val ndcX = (2f * screenX / viewWidth) - 1f
        val ndcY = 1f - (2f * screenY / viewHeight)

        val nearP = multiplyMV(invVpMatrix, floatArrayOf(ndcX, ndcY, -1f, 1f))
        val farP = multiplyMV(invVpMatrix, floatArrayOf(ndcX, ndcY, 1f, 1f))
        if (nearP[3] == 0f || farP[3] == 0f) return null

        val nx = nearP[0] / nearP[3]
        val ny = nearP[1] / nearP[3]
        val nz = nearP[2] / nearP[3]
        val fx = farP[0] / farP[3]
        val fy = farP[1] / farP[3]
        val fz = farP[2] / farP[3]

        val dy = fy - ny
        if (abs(dy) < 1e-5f) return null
        val t = (BilliardConstants.BALL_RADIUS - ny) / dy
        if (t < 0f) return null
        return (nx + (fx - nx) * t) to (nz + (fz - nz) * t)
    }

    fun render(
        scope: DrawScope,
        balls: List<BallState>,
        gamePhase: GamePhase,
        aimAngleRad: Float,
        cuePullback: Float,
        showCueStick: Boolean,
        aimGuide: AimGuideResult?,
        topDownMode: Boolean,
        cueStick: CueStickItem,
        tableTheme: TableThemeItem
    ) {
        viewWidth = scope.size.width.coerceAtLeast(1f)
        viewHeight = scope.size.height.coerceAtLeast(1f)
        aspectRatio = viewWidth / viewHeight

        val fov = if (aspectRatio >= 1f) 42f else 48f
        perspectiveM(projMatrix, fov, aspectRatio, 0.08f, 22f)
        setLookAtM(viewMatrix, camX, camY, camZ, lookX, lookY, lookZ, upX, upY, upZ)
        multiplyMM(vpMatrix, projMatrix, viewMatrix)
        invertM(invVpMatrix, vpMatrix)

        // Extract camera basis vectors for billboard/ray sphere projection
        val fx = lookX - camX; val fy = lookY - camY; val fz = lookZ - camZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(0.001f)
        camFwdX = fx / fLen; camFwdY = fy / fLen; camFwdZ = fz / fLen

        // right = fwd x up
        val rx = camFwdY * upZ - camFwdZ * upY
        val ry = camFwdZ * upX - camFwdX * upZ
        val rz = camFwdX * upY - camFwdY * upX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        camRightX = rx / rLen; camRightY = ry / rLen; camRightZ = rz / rLen

        // up = right x fwd
        camUpX = camRightY * camFwdZ - camRightZ * camFwdY
        camUpY = camRightZ * camFwdX - camRightX * camFwdZ
        camUpZ = camRightX * camFwdY - camRightY * camFwdX

        // 1. Lounge Floor Backdrop & Ambient Pool-Lamp Glow
        scope.drawRect(color = Color(0xFF0A0E0C))
        drawFloorGridAndLegs(scope)

        // 2. Table Apron, Felt Surface, Lines & Pockets
        drawTableAndRails(scope, tableTheme)

        // 3. Ball Drop Shadows
        drawBallShadows(scope, balls)

        // 4. Aim Guide & Ghost Ball
        if (showCueStick && (gamePhase == GamePhase.AIMING || gamePhase == GamePhase.SHOOTING_ANIM)) {
            drawAimGuide(scope, balls, aimGuide)
        }

        // 5. Depth-sorted Balls + Tapered 3D Cue Stick
        val drawCue = showCueStick && (gamePhase == GamePhase.AIMING || gamePhase == GamePhase.SHOOTING_ANIM)
        drawBallsAndCue(scope, balls, drawCue, aimAngleRad, cuePullback, cueStick)
    }

    private fun project(x: Float, y: Float, z: Float): ProjectedPoint? {
        val cx = vpMatrix[0] * x + vpMatrix[4] * y + vpMatrix[8] * z + vpMatrix[12]
        val cy = vpMatrix[1] * x + vpMatrix[5] * y + vpMatrix[9] * z + vpMatrix[13]
        val cw = vpMatrix[3] * x + vpMatrix[7] * y + vpMatrix[11] * z + vpMatrix[15]
        if (cw <= 0.05f) return null
        val ndcX = cx / cw
        val ndcY = cy / cw
        val sx = (ndcX + 1f) * 0.5f * viewWidth
        val sy = (1f - ndcY) * 0.5f * viewHeight
        val dx = x - camX; val dy = y - camY; val dz = z - camZ
        return ProjectedPoint(sx, sy, sqrt(dx * dx + dy * dy + dz * dz))
    }

    private fun shadeColor(baseRgb: FloatArray, nx: Float, ny: Float, nz: Float, wx: Float, wy: Float, wz: Float, shininess: Float, specStrength: Float): Color {
        val vx = camX - wx; val vy = camY - wy; val vz = camZ - wz
        val vLen = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(0.001f)
        val nvx = vx / vLen; val nvy = vy / vLen; val nvz = vz / vLen

        val l1x = -0.42f - wx; val l1y = 2.2f - wy; val l1z = 0.15f - wz
        val l1Len = sqrt(l1x * l1x + l1y * l1y + l1z * l1z).coerceAtLeast(0.001f)
        val nl1x = l1x / l1Len; val nl1y = l1y / l1Len; val nl1z = l1z / l1Len

        val l2x = 0.42f - wx; val l2y = 2.2f - wy; val l2z = -0.15f - wz
        val l2Len = sqrt(l2x * l2x + l2y * l2y + l2z * l2z).coerceAtLeast(0.001f)
        val nl2x = l2x / l2Len; val nl2y = l2y / l2Len; val nl2z = l2z / l2Len

        val diff1 = max(nx * nl1x + ny * nl1y + nz * nl1z, 0f)
        val diff2 = max(nx * nl2x + ny * nl2y + nz * nl2z, 0f)

        val h1x = nl1x + nvx; val h1y = nl1y + nvy; val h1z = nl1z + nvz
        val h1Len = sqrt(h1x * h1x + h1y * h1y + h1z * h1z).coerceAtLeast(0.001f)
        val nh1 = max((nx * h1x + ny * h1y + nz * h1z) / h1Len, 0.0001f)
        val spec1 = nh1.toDouble().pow(shininess.toDouble()).toFloat() * specStrength

        val h2x = nl2x + nvx; val h2y = nl2y + nvy; val h2z = nl2z + nvz
        val h2Len = sqrt(h2x * h2x + h2y * h2y + h2z * h2z).coerceAtLeast(0.001f)
        val nh2 = max((nx * h2x + ny * h2y + nz * h2z) / h2Len, 0.0001f)
        val spec2 = nh2.toDouble().pow(shininess.toDouble()).toFloat() * specStrength * 0.75f

        val distCenter = sqrt((wx * 0.75f) * (wx * 0.75f) + (wz * 1.1f) * (wz * 1.1f))
        val lampCone = (1.12f - distCenter * 0.28f).coerceIn(0.42f, 1.08f)

        val r = (baseRgb[0] * (0.32f + diff1 * 0.56f + diff2 * 0.44f) * lampCone + spec1 + spec2).coerceIn(0f, 1f)
        val g = (baseRgb[1] * (0.32f + diff1 * 0.56f + diff2 * 0.44f) * lampCone + (spec1 + spec2) * 0.98f).coerceIn(0f, 1f)
        val b = (baseRgb[2] * (0.32f + diff1 * 0.56f + diff2 * 0.44f) * lampCone + (spec1 + spec2) * 0.93f).coerceIn(0f, 1f)
        return Color(r, g, b, 1f)
    }

    private fun drawFloorGridAndLegs(scope: DrawScope) {
        // Subtle floor grid lines around the table
        val floorColor = Color(0xFF141A17)
        val gridLineColor = Color(0xFF1E2622)
        val floorQuad = listOf(
            project(-3.5f, -0.45f, -2.5f),
            project(3.5f, -0.45f, -2.5f),
            project(3.5f, -0.45f, 2.5f),
            project(-3.5f, -0.45f, 2.5f)
        )
        if (floorQuad.all { it != null }) {
            val p = Path().apply {
                moveTo(floorQuad[0]!!.x, floorQuad[0]!!.y)
                lineTo(floorQuad[1]!!.x, floorQuad[1]!!.y)
                lineTo(floorQuad[2]!!.x, floorQuad[2]!!.y)
                lineTo(floorQuad[3]!!.x, floorQuad[3]!!.y)
                close()
            }
            scope.drawPath(p, color = floorColor)
        }
        var gx = -3.0f
        while (gx <= 3.0f) {
            val a = project(gx, -0.449f, -2.2f)
            val b = project(gx, -0.449f, 2.2f)
            if (a != null && b != null) {
                scope.drawLine(gridLineColor, Offset(a.x, a.y), Offset(b.x, b.y), strokeWidth = 1f)
            }
            gx += 0.5f
        }
        var gz = -2.0f
        while (gz <= 2.0f) {
            val a = project(-3.0f, -0.449f, gz)
            val b = project(3.0f, -0.449f, gz)
            if (a != null && b != null) {
                scope.drawLine(gridLineColor, Offset(a.x, a.y), Offset(b.x, b.y), strokeWidth = 1f)
            }
            gz += 0.5f
        }

        // 4 Mahogany Table Legs + Lower Apron
        val legRgb = floatArrayOf(0.14f, 0.07f, 0.04f)
        for ((lx, lz) in listOf(-0.95f to -0.44f, 0.95f to -0.44f, -0.95f to 0.44f, 0.95f to 0.44f)) {
            drawShadedBox(scope, lx, -0.28f, lz, 0.11f, 0.34f, 0.11f, legRgb, 28f, 0.2f)
        }
        val hw = BilliardConstants.HALF_W
        val hh = BilliardConstants.HALF_H
        val rt = BilliardConstants.RAIL_THICKNESS
        drawShadedBox(
            scope, 0f, -0.095f, 0f,
            hw * 2f + rt * 2f - 0.05f, 0.18f, hh * 2f + rt * 2f - 0.05f,
            floatArrayOf(0.16f, 0.09f, 0.055f), 28f, 0.18f
        )
    }

    private fun drawTableAndRails(scope: DrawScope, tableTheme: TableThemeItem) {
        val hw = BilliardConstants.HALF_W
        val hh = BilliardConstants.HALF_H
        val rt = BilliardConstants.RAIL_THICKNESS
        val ch = BilliardConstants.CUSHION_HEIGHT

        // Felt Bed (subdivided into 4x2 grid for smooth overhead twin-lamp lighting cone!)
        val feltRgb = hexToRgb(tableTheme.feltMainHex)
        val nxDiv = 6
        val nzDiv = 4
        val minX = -(hw + 0.025f)
        val maxX = hw + 0.025f
        val minZ = -(hh + 0.025f)
        val maxZ = hh + 0.025f
        val stepX = (maxX - minX) / nxDiv
        val stepZ = (maxZ - minZ) / nzDiv
        for (ix in 0 until nxDiv) {
            for (iz in 0 until nzDiv) {
                val x0 = minX + ix * stepX
                val x1 = x0 + stepX
                val z0 = minZ + iz * stepZ
                val z1 = z0 + stepZ
                val p0 = project(x0, 0f, z0) ?: continue
                val p1 = project(x1, 0f, z0) ?: continue
                val p2 = project(x1, 0f, z1) ?: continue
                val p3 = project(x0, 0f, z1) ?: continue
                val col = shadeColor(feltRgb, 0f, 1f, 0f, (x0 + x1) * 0.5f, 0f, (z0 + z1) * 0.5f, 10f, 0.06f)
                val path = Path().apply {
                    moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
                }
                scope.drawPath(path, color = col)
            }
        }

        // Baulk Headstring Line & Spots
        val baulkA = project(-0.58f, 0.001f, -hh + 0.02f)
        val baulkB = project(-0.58f, 0.001f, hh - 0.02f)
        if (baulkA != null && baulkB != null) {
            scope.drawLine(Color.White.copy(alpha = 0.22f), Offset(baulkA.x, baulkA.y), Offset(baulkB.x, baulkB.y), strokeWidth = 1.5f)
        }
        for ((sx, sz) in listOf(-0.58f to 0f, 0.52f to 0f)) {
            val sp = project(sx, 0.001f, sz)
            val spR = project(sx + 0.011f, 0.001f, sz)
            if (sp != null && spR != null) {
                val rad = abs(spR.x - sp.x).coerceIn(2f, 8f)
                scope.drawCircle(Color.White.copy(alpha = 0.35f), radius = rad, center = Offset(sp.x, sp.y))
            }
        }

        // 6 Pockets & Metallic Rims
        val mRgb = hexToRgb(tableTheme.metalTrimHex)
        val rimColor = Color((mRgb[0] * 0.72f).coerceIn(0f, 1f), (mRgb[1] * 0.72f).coerceIn(0f, 1f), (mRgb[2] * 0.72f).coerceIn(0f, 1f))
        for (p in BilliardConstants.POCKETS) {
            drawProjectedDisc(scope, p.x, 0.002f, p.z, p.radius * 1.07f, rimColor)
            drawProjectedDisc(scope, p.x, 0.0025f, p.z, p.radius * 0.90f, Color(0xFF060708))
        }

        // Cushions
        val cRgb = hexToRgb(tableTheme.feltCushionHex)
        val cornerGap = 0.095f
        val sideGap = 0.072f
        val halfSegLen = hw - cornerGap - sideGap
        val sideSegLen = (hh - cornerGap) * 2f

        val longCentersX = floatArrayOf(-(sideGap + halfSegLen * 0.5f), sideGap + halfSegLen * 0.5f)
        for (cx in longCentersX) {
            drawShadedBox(scope, cx, ch * 0.45f, -hh - 0.018f, halfSegLen, ch * 0.92f, 0.038f, cRgb, 16f, 0.08f)
            drawShadedBox(scope, cx, ch * 0.45f, hh + 0.018f, halfSegLen, ch * 0.92f, 0.038f, cRgb, 16f, 0.08f)
        }
        drawShadedBox(scope, -hw - 0.018f, ch * 0.45f, 0f, 0.038f, ch * 0.92f, sideSegLen, cRgb, 16f, 0.08f)
        drawShadedBox(scope, hw + 0.018f, ch * 0.45f, 0f, 0.038f, ch * 0.92f, sideSegLen, cRgb, 16f, 0.08f)

        // Wood Frame Rails
        val wRgb = hexToRgb(tableTheme.woodFrameHex)
        val outerW = hw * 2f + rt * 2f
        val outerH = hh * 2f + rt * 2f
        val railY = ch * 0.48f
        val railH = ch * 1.18f

        val railBoxes = mutableListOf<BoxSpec>()
        railBoxes += BoxSpec(0f, railY, -hh - rt * 0.55f, outerW, railH, rt * 0.74f, wRgb, 64f, 0.32f)
        railBoxes += BoxSpec(0f, railY, hh + rt * 0.55f, outerW, railH, rt * 0.74f, wRgb, 64f, 0.32f)
        railBoxes += BoxSpec(-hw - rt * 0.55f, railY, 0f, rt * 0.74f, railH, outerH - rt * 1.4f, wRgb, 64f, 0.32f)
        railBoxes += BoxSpec(hw + rt * 0.55f, railY, 0f, rt * 0.74f, railH, outerH - rt * 1.4f, wRgb, 64f, 0.32f)

        val cornerOffsets = listOf(
            -hw - rt * 0.55f to -hh - rt * 0.55f,
            hw + rt * 0.55f to -hh - rt * 0.55f,
            -hw - rt * 0.55f to hh + rt * 0.55f,
            hw + rt * 0.55f to hh + rt * 0.55f
        )
        for ((cx, cz) in cornerOffsets) {
            railBoxes += BoxSpec(cx, railY + 0.004f, cz, rt * 0.84f, railH + 0.008f, rt * 0.84f, mRgb, 110f, 0.55f)
        }
        railBoxes += BoxSpec(0f, railY + 0.004f, -hh - rt * 0.55f, 0.14f, railH + 0.008f, rt * 0.80f, mRgb, 110f, 0.55f)
        railBoxes += BoxSpec(0f, railY + 0.004f, hh + rt * 0.55f, 0.14f, railH + 0.008f, rt * 0.80f, mRgb, 110f, 0.55f)

        // Sort rails/plates back-to-front relative to camera
        railBoxes.sortByDescending { b ->
            val dx = b.x - camX; val dy = b.y - camY; val dz = b.z - camZ
            dx * dx + dy * dy + dz * dz
        }
        for (box in railBoxes) {
            drawShadedBox(scope, box.x, box.y, box.z, box.sx, box.sy, box.sz, box.rgb, box.shininess, box.spec)
        }

        // Diamond Sights on top of rails
        val sightColor = Color(mRgb[0], mRgb[1], mRgb[2], 0.95f)
        val diamondX = floatArrayOf(-0.84f, -0.56f, -0.28f, 0.28f, 0.56f, 0.84f)
        val topSightY = railY + railH * 0.52f
        for (dx in diamondX) {
            drawProjectedDisc(scope, dx, topSightY, -hh - rt * 0.55f, 0.009f, sightColor, 6)
            drawProjectedDisc(scope, dx, topSightY, hh + rt * 0.55f, 0.009f, sightColor, 6)
        }
        val diamondZ = floatArrayOf(-0.28f, 0f, 0.28f)
        for (dz in diamondZ) {
            drawProjectedDisc(scope, -hw - rt * 0.55f, topSightY, dz, 0.009f, sightColor, 6)
            drawProjectedDisc(scope, hw + rt * 0.55f, topSightY, dz, 0.009f, sightColor, 6)
        }
    }

    private fun drawBallShadows(scope: DrawScope, balls: List<BallState>) {
        val r = BilliardConstants.BALL_RADIUS
        for (b in balls) {
            if (b.pocketed && b.pocketAnim >= 0.45f) continue
            val alpha = if (b.pocketed) (1f - b.pocketAnim * 2f).coerceIn(0f, 0.48f) else 0.48f
            drawProjectedDisc(scope, b.x + 0.004f, 0.002f, b.z + 0.005f, r * 1.15f, Color.Black.copy(alpha = alpha * 0.45f), 14)
            drawProjectedDisc(scope, b.x, 0.0024f, b.z, r * 0.78f, Color.Black.copy(alpha = alpha * 0.65f), 14)
        }
    }

    private fun drawAimGuide(scope: DrawScope, balls: List<BallState>, guide: AimGuideResult?) {
        if (guide == null) return
        val cue = balls.firstOrNull() ?: return
        if (cue.pocketed) return

        val r = BilliardConstants.BALL_RADIUS
        val pStart = project(guide.startX, r * 0.48f, guide.startZ)
        val pEnd = project(guide.endX, r * 0.48f, guide.endZ)
        if (pStart != null && pEnd != null) {
            scope.drawLine(
                color = Color(1f, 0.96f, 0.78f, 0.85f),
                start = Offset(pStart.x, pStart.y),
                end = Offset(pEnd.x, pEnd.y),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
        }

        // Ghost ball ring at impact point
        drawProjectedRing(scope, guide.endX, 0.004f, guide.endZ, r, Color(1f, 0.95f, 0.65f, 0.78f))

        if (guide.hasTargetDir) {
            val tLen = 0.24f
            val tx0 = guide.endX + guide.targetDirX * (r * 2f)
            val tz0 = guide.endZ + guide.targetDirZ * (r * 2f)
            val tx1 = tx0 + guide.targetDirX * tLen
            val tz1 = tz0 + guide.targetDirZ * tLen
            val tp0 = project(tx0, r * 0.48f, tz0)
            val tp1 = project(tx1, r * 0.48f, tz1)
            if (tp0 != null && tp1 != null) {
                scope.drawLine(
                    color = Color(0.22f, 0.94f, 0.65f, 0.92f),
                    start = Offset(tp0.x, tp0.y),
                    end = Offset(tp1.x, tp1.y),
                    strokeWidth = 3.0f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    private fun drawBallsAndCue(
        scope: DrawScope,
        balls: List<BallState>,
        drawCue: Boolean,
        aimAngleRad: Float,
        cuePullback: Float,
        cueStick: CueStickItem
    ) {
        val cue = balls.firstOrNull()
        val cueCenterDist = if (cue != null) {
            val pullbackDist = 0.048f + cuePullback * 0.28f + 0.55f
            val cx = cue.x - cos(aimAngleRad) * pullbackDist
            val cz = cue.z - sin(aimAngleRad) * pullbackDist
            val dx = cx - camX; val dy = 0.09f - camY; val dz = cz - camZ
            sqrt(dx * dx + dy * dy + dz * dz)
        } else 999f

        val sortedBalls = balls
            .filter { !(it.pocketed && it.pocketAnim >= 1f) }
            .map { b ->
                val dx = b.x - camX; val dy = b.y - camY; val dz = b.z - camZ
                b to sqrt(dx * dx + dy * dy + dz * dz)
            }
            .sortedByDescending { it.second }

        var cueDrawn = false
        for ((ball, dist) in sortedBalls) {
            if (drawCue && !cueDrawn && cueCenterDist > dist) {
                drawCueStick3D(scope, cue, aimAngleRad, cuePullback, cueStick)
                cueDrawn = true
            }
            drawRayShadedBall(scope, ball)
        }
        if (drawCue && !cueDrawn) {
            drawCueStick3D(scope, cue, aimAngleRad, cuePullback, cueStick)
        }
    }

    private fun drawRayShadedBall(scope: DrawScope, ball: BallState) {
        val r = BilliardConstants.BALL_RADIUS
        val pCenter = project(ball.x, ball.y, ball.z) ?: return
        val pRight = project(ball.x + camRightX * r, ball.y + camRightY * r, ball.z + camRightZ * r) ?: return
        val rPx = sqrt((pRight.x - pCenter.x) * (pRight.x - pCenter.x) + (pRight.y - pCenter.y) * (pRight.y - pCenter.y))
        if (rPx < 2.2f) return

        val half = ceil(rPx).toInt().coerceIn(4, maxSprite / 2 - 2)
        val size = half * 2 + 1
        val tex = ballTextures[ball.id.coerceIn(0, 15)]
        val invR = 1f / rPx

        // Inverse quaternion conjugate to transform world normal -> ball texture space
        val iqw = ball.qw
        val iqx = -ball.qx
        val iqy = -ball.qy
        val iqz = -ball.qz

        // Pocket depth fade if dropping
        val pocketFade = if (ball.pocketed) (1f - ball.pocketAnim * 0.72f).coerceIn(0.2f, 1f) else 1f

        val l1x0 = -0.42f - ball.x; val l1y0 = 2.2f - ball.y; val l1z0 = 0.15f - ball.z
        val l1Len = sqrt(l1x0 * l1x0 + l1y0 * l1y0 + l1z0 * l1z0).coerceAtLeast(0.001f)
        val l1x = l1x0 / l1Len; val l1y = l1y0 / l1Len; val l1z = l1z0 / l1Len

        val l2x0 = 0.42f - ball.x; val l2y0 = 2.2f - ball.y; val l2z0 = -0.15f - ball.z
        val l2Len = sqrt(l2x0 * l2x0 + l2y0 * l2y0 + l2z0 * l2z0).coerceAtLeast(0.001f)
        val l2x = l2x0 / l2Len; val l2y = l2y0 / l2Len; val l2z = l2z0 / l2Len

        val vx0 = camX - ball.x; val vy0 = camY - ball.y; val vz0 = camZ - ball.z
        val vLen = sqrt(vx0 * vx0 + vy0 * vy0 + vz0 * vz0).coerceAtLeast(0.001f)
        val vx = vx0 / vLen; val vy = vy0 / vLen; val vz = vz0 / vLen

        val h1x0 = l1x + vx; val h1y0 = l1y + vy; val h1z0 = l1z + vz
        val h1Len = sqrt(h1x0 * h1x0 + h1y0 * h1y0 + h1z0 * h1z0).coerceAtLeast(0.001f)
        val h1x = h1x0 / h1Len; val h1y = h1y0 / h1Len; val h1z = h1z0 / h1Len

        val h2x0 = l2x + vx; val h2y0 = l2y + vy; val h2z0 = l2z + vz
        val h2Len = sqrt(h2x0 * h2x0 + h2y0 * h2y0 + h2z0 * h2z0).coerceAtLeast(0.001f)
        val h2x = h2x0 / h2Len; val h2y = h2y0 / h2Len; val h2z = h2z0 / h2Len

        val distCenter = sqrt((ball.x * 0.75f) * (ball.x * 0.75f) + (ball.z * 1.1f) * (ball.z * 1.1f))
        val lampCone = (1.12f - distCenter * 0.28f).coerceIn(0.42f, 1.08f) * pocketFade

        val ballIdx = ball.id.coerceIn(0, 15)
        var img = ballImages[ballIdx]
        if (img == null || img.width != size || img.height != size) {
            img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            ballImages[ballIdx] = img
        }
        val pixels = (img.raster.dataBuffer as DataBufferInt).data

        var idx = 0
        val twoPi = (2.0 * PI).toFloat()
        val piF = PI.toFloat()

        for (py in 0 until size) {
            val dy = (half - py) * invR
            val dy2 = dy * dy
            for (px in 0 until size) {
                val dx = (px - half) * invR
                val d2 = dx * dx + dy2
                if (d2 > 1.0f) {
                    val distFromEdge = sqrt(d2) - 1.0f
                    if (distFromEdge * rPx < 1.1f) {
                        val aaAlpha = ((1.1f - distFromEdge * rPx) / 1.1f).coerceIn(0f, 1f)
                        val nzCam = 0.05f
                        val invD = 1f / sqrt(d2)
                        val adx = dx * invD
                        val ady = dy * invD
                        val nx = camRightX * adx + camUpX * ady - camFwdX * nzCam
                        val ny = camRightY * adx + camUpY * ady - camFwdY * nzCam
                        val nz = camRightZ * adx + camUpZ * ady - camFwdZ * nzCam
                        val (rC, gC, bC) = shadeBallPixel(
                            nx, ny, nz, iqw, iqx, iqy, iqz, tex,
                            l1x, l1y, l1z, l2x, l2y, l2z, vx, vy, vz,
                            h1x, h1y, h1z, h2x, h2y, h2z, lampCone, twoPi, piF
                        )
                        val aInt = (aaAlpha * 255f).toInt().coerceIn(0, 255)
                        val rInt = (rC * 255f).toInt().coerceIn(0, 255)
                        val gInt = (gC * 255f).toInt().coerceIn(0, 255)
                        val bInt = (bC * 255f).toInt().coerceIn(0, 255)
                        pixels[idx++] = (aInt shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
                    } else {
                        pixels[idx++] = 0
                    }
                    continue
                }

                val nzCam = sqrt((1f - d2).coerceAtLeast(0f))
                val nx = camRightX * dx + camUpX * dy - camFwdX * nzCam
                val ny = camRightY * dx + camUpY * dy - camFwdY * nzCam
                val nz = camRightZ * dx + camUpZ * dy - camFwdZ * nzCam

                val (rC, gC, bC) = shadeBallPixel(
                    nx, ny, nz, iqw, iqx, iqy, iqz, tex,
                    l1x, l1y, l1z, l2x, l2y, l2z, vx, vy, vz,
                    h1x, h1y, h1z, h2x, h2y, h2z, lampCone, twoPi, piF
                )

                val rInt = (rC * 255f).toInt().coerceIn(0, 255)
                val gInt = (gC * 255f).toInt().coerceIn(0, 255)
                val bInt = (bC * 255f).toInt().coerceIn(0, 255)
                pixels[idx++] = (0xFF shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
            }
        }

        scope.drawImage(
            image = img.toComposeImageBitmap(),
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(size, size),
            dstOffset = IntOffset(pCenter.x.roundToInt() - half, pCenter.y.roundToInt() - half),
            dstSize = IntSize(size, size)
        )
    }

    private fun shadeBallPixel(
        nx: Float, ny: Float, nz: Float,
        iqw: Float, iqx: Float, iqy: Float, iqz: Float,
        tex: IntArray,
        l1x: Float, l1y: Float, l1z: Float,
        l2x: Float, l2y: Float, l2z: Float,
        vx: Float, vy: Float, vz: Float,
        h1x: Float, h1y: Float, h1z: Float,
        h2x: Float, h2y: Float, h2z: Float,
        lampCone: Float, twoPi: Float, piF: Float
    ): Triple<Float, Float, Float> {
        // Rotate normal by inverse quaternion q^-1 * N * q
        val tx = 2f * (iqy * nz - iqz * ny)
        val ty = 2f * (iqz * nx - iqx * nz)
        val tz = 2f * (iqx * ny - iqy * nx)
        val lx = nx + iqw * tx + (iqy * tz - iqz * ty)
        val ly = ny + iqw * ty + (iqz * tx - iqx * tz)
        val lz = nz + iqw * tz + (iqx * ty - iqy * tx)

        var u = atan2(lz, lx) / twoPi
        if (u < 0f) u += 1f
        val v = acos(ly.coerceIn(-1f, 1f)) / piF

        val ui = (u * (ballTexW - 1)).toInt().coerceIn(0, ballTexW - 1)
        val vi = (v * (ballTexH - 1)).toInt().coerceIn(0, ballTexH - 1)
        val argb = tex[vi * ballTexW + ui]

        val baseR = ((argb ushr 16) and 0xFF) / 255f
        val baseG = ((argb ushr 8) and 0xFF) / 255f
        val baseB = (argb and 0xFF) / 255f

        val diff1 = max(nx * l1x + ny * l1y + nz * l1z, 0f)
        val diff2 = max(nx * l2x + ny * l2y + nz * l2z, 0f)

        val nh1 = max(nx * h1x + ny * h1y + nz * h1z, 0f)
        val nh2 = max(nx * h2x + ny * h2y + nz * h2z, 0f)
        // Fast high-shininess (~128) specular lobe: x^128
        val s1a = nh1 * nh1; val s1b = s1a * s1a; val s1c = s1b * s1b; val s1d = s1c * s1c
        val s1e = s1d * s1d; val s1f = s1e * s1e; val spec1 = s1f * s1f * 0.62f

        val s2a = nh2 * nh2; val s2b = s2a * s2a; val s2c = s2b * s2b; val s2d = s2c * s2c
        val s2e = s2d * s2d; val s2f = s2e * s2e; val spec2 = s2f * s2f * 0.46f

        val ndotv = (nx * vx + ny * vy + nz * vz).coerceIn(0f, 0.9999f)
        val oneMinusV = 1f - ndotv
        val fresnel = oneMinusV * oneMinusV * oneMinusV * 0.15f

        val litFactor = (0.34f + diff1 * 0.56f + diff2 * 0.44f) * lampCone
        val specSum = spec1 + spec2 + fresnel
        val outR = (baseR * litFactor + specSum).coerceIn(0f, 1f)
        val outG = (baseG * litFactor + specSum * 0.98f).coerceIn(0f, 1f)
        val outB = (baseB * litFactor + specSum * 0.94f).coerceIn(0f, 1f)
        return Triple(outR, outG, outB)
    }

    private fun drawCueStick3D(
        scope: DrawScope,
        cue: BallState?,
        aimAngleRad: Float,
        cuePullback: Float,
        cueStick: CueStickItem
    ) {
        if (cue == null || cue.pocketed) return
        val dirX = cos(aimAngleRad)
        val dirZ = sin(aimAngleRad)
        val pullbackDist = 0.048f + cuePullback * 0.28f
        val elevRad = 0.11f
        val cosE = cos(elevRad)
        val sinE = sin(elevRad)

        val shaftLen = 0.65f
        val buttLen = 0.52f

        val shaftRgb = hexToRgb(cueStick.shaftColorHex)
        val buttRgb = hexToRgb(cueStick.buttColorHex)
        val accentRgb = hexToRgb(cueStick.accentColorHex)

        // Subtle cue shadow on table felt
        val pShadow0 = project(cue.x - dirX * pullbackDist * cosE, 0.003f, cue.z - dirZ * pullbackDist * cosE)
        val pShadow1 = project(cue.x - dirX * (pullbackDist + 1.15f) * cosE, 0.003f, cue.z - dirZ * (pullbackDist + 1.15f) * cosE)
        if (pShadow0 != null && pShadow1 != null) {
            scope.drawLine(
                color = Color.Black.copy(alpha = 0.30f),
                start = Offset(pShadow0.x, pShadow0.y),
                end = Offset(pShadow1.x, pShadow1.y),
                strokeWidth = 7f,
                cap = StrokeCap.Round
            )
        }

        fun drawSegment(distStart: Float, length: Float, radius: Float, rgb: FloatArray) {
            val distEnd = distStart + length
            val d0 = pullbackDist + distStart
            val d1 = pullbackDist + distEnd

            val x0 = cue.x - dirX * d0 * cosE
            val y0 = BilliardConstants.BALL_RADIUS + sinE * d0
            val z0 = cue.z - dirZ * d0 * cosE

            val x1 = cue.x - dirX * d1 * cosE
            val y1 = BilliardConstants.BALL_RADIUS + sinE * d1
            val z1 = cue.z - dirZ * d1 * cosE

            val p0 = project(x0, y0, z0) ?: return
            val p1 = project(x1, y1, z1) ?: return
            val p0R = project(x0 - dirZ * radius, y0 + radius * 0.3f, z0 + dirX * radius)
            val widthPx = if (p0R != null) {
                (sqrt((p0R.x - p0.x) * (p0R.x - p0.x) + (p0R.y - p0.y) * (p0R.y - p0.y)) * 2.2f).coerceIn(3f, 26f)
            } else 8f

            val baseColor = Color(rgb[0], rgb[1], rgb[2])
            val hlColor = Color(
                (rgb[0] * 1.25f + 0.14f).coerceIn(0f, 1f),
                (rgb[1] * 1.25f + 0.14f).coerceIn(0f, 1f),
                (rgb[2] * 1.25f + 0.14f).coerceIn(0f, 1f)
            )
            scope.drawLine(baseColor, Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = widthPx, cap = StrokeCap.Round)
            scope.drawLine(hlColor.copy(alpha = 0.55f), Offset(p0.x, p0.y - 1f), Offset(p1.x, p1.y - 1f), strokeWidth = (widthPx * 0.32f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        }

        // Draw back-to-front (butt -> accent -> shaft -> ferrule -> tip) so tip sits cleanly over shaft
        drawSegment(0.060f + shaftLen, buttLen, 0.0135f, buttRgb)
        drawSegment(0.034f + shaftLen, 0.026f, 0.0112f, accentRgb)
        drawSegment(0.034f, shaftLen, 0.0085f, shaftRgb)
        drawSegment(0.012f, 0.022f, 0.0065f, floatArrayOf(0.96f, 0.94f, 0.88f))
        drawSegment(0.00f, 0.012f, 0.0062f, floatArrayOf(0.16f, 0.52f, 0.88f))
    }

    private fun drawProjectedDisc(scope: DrawScope, cx: Float, cy: Float, cz: Float, radius: Float, color: Color, segments: Int = 20) {
        val path = Path()
        var started = false
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val px = cx + cos(ang) * radius
            val pz = cz + sin(ang) * radius
            val p = project(px, cy, pz) ?: continue
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        }
        if (started) {
            path.close()
            scope.drawPath(path, color = color)
        }
    }

    private fun drawProjectedRing(scope: DrawScope, cx: Float, cy: Float, cz: Float, radius: Float, color: Color, segments: Int = 24) {
        val path = Path()
        var started = false
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val p = project(cx + cos(ang) * radius, cy, cz + sin(ang) * radius) ?: continue
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        }
        if (started) {
            path.close()
            scope.drawPath(path, color = color, style = Stroke(width = 2.4f))
        }
    }

    private fun drawShadedBox(
        scope: DrawScope,
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        rgb: FloatArray, shininess: Float, spec: Float
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz

        // Only draw visible faces (back-face culled against camPos)
        // Top (+Y)
        if (camY > y1) drawQuad(scope, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, cx, y1, cz, rgb, shininess, spec)
        // Front (+Z)
        if (camZ > z1) drawQuad(scope, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, 1f, cx, cy, z1, rgb, shininess, spec)
        // Back (-Z)
        if (camZ < z0) drawQuad(scope, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, -1f, cx, cy, z0, rgb, shininess, spec)
        // Right (+X)
        if (camX > x1) drawQuad(scope, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1f, 0f, 0f, x1, cy, cz, rgb, shininess, spec)
        // Left (-X)
        if (camX < x0) drawQuad(scope, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1f, 0f, 0f, x0, cy, cz, rgb, shininess, spec)
    }

    private fun drawQuad(
        scope: DrawScope,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float,
        nx: Float, ny: Float, nz: Float,
        wx: Float, wy: Float, wz: Float,
        rgb: FloatArray, shininess: Float, spec: Float
    ) {
        val p0 = project(ax, ay, az) ?: return
        val p1 = project(bx, by, bz) ?: return
        val p2 = project(cx, cy, cz) ?: return
        val p3 = project(dx, dy, dz) ?: return
        val col = shadeColor(rgb, nx, ny, nz, wx, wy, wz, shininess, spec)
        val path = Path().apply {
            moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
        }
        scope.drawPath(path, color = col)
    }

    private fun hexToRgb(hex: Int): FloatArray {
        val r = ((hex ushr 16) and 0xFF) / 255f
        val g = ((hex ushr 8) and 0xFF) / 255f
        val b = (hex and 0xFF) / 255f
        return floatArrayOf(r, g, b)
    }

    private data class ProjectedPoint(val x: Float, val y: Float, val dist: Float)
    private data class BoxSpec(
        val x: Float, val y: Float, val z: Float,
        val sx: Float, val sy: Float, val sz: Float,
        val rgb: FloatArray, val shininess: Float, val spec: Float
    )

    // --- Pure Kotlin 4x4 Column-Major Matrix Operations matching Android android.opengl.Matrix ---
    private fun perspectiveM(m: FloatArray, fovyDeg: Float, aspect: Float, zNear: Float, zFar: Float) {
        val f = 1f / tan((fovyDeg * PI / 360.0).toFloat())
        val rangeRecip = 1f / (zNear - zFar)
        m.fill(0f)
        m[0] = f / aspect
        m[5] = f
        m[10] = (zFar + zNear) * rangeRecip
        m[11] = -1f
        m[14] = 2f * zFar * zNear * rangeRecip
    }

    private fun setLookAtM(
        rm: FloatArray,
        eyeX: Float, eyeY: Float, eyeZ: Float,
        centerX: Float, centerY: Float, centerZ: Float,
        upX: Float, upY: Float, upZ: Float
    ) {
        var fx = centerX - eyeX; var fy = centerY - eyeY; var fz = centerZ - eyeZ
        val rlf = 1f / sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6f)
        fx *= rlf; fy *= rlf; fz *= rlf

        var sx = fy * upZ - fz * upY
        var sy = fz * upX - fx * upZ
        var sz = fx * upY - fy * upX
        val rls = 1f / sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f)
        sx *= rls; sy *= rls; sz *= rls

        val ux = sy * fz - sz * fy
        val uy = sz * fx - sx * fz
        val uz = sx * fy - sy * fx

        rm[0] = sx; rm[1] = ux; rm[2] = -fx; rm[3] = 0f
        rm[4] = sy; rm[5] = uy; rm[6] = -fy; rm[7] = 0f
        rm[8] = sz; rm[9] = uz; rm[10] = -fz; rm[11] = 0f
        rm[12] = -(sx * eyeX + sy * eyeY + sz * eyeZ)
        rm[13] = -(ux * eyeX + uy * eyeY + uz * eyeZ)
        rm[14] = (fx * eyeX + fy * eyeY + fz * eyeZ)
        rm[15] = 1f
    }

    private fun multiplyMM(r: FloatArray, a: FloatArray, b: FloatArray) {
        for (i in 0 until 4) {
            val ai0 = a[i]; val ai1 = a[i + 4]; val ai2 = a[i + 8]; val ai3 = a[i + 12]
            r[i] = ai0 * b[0] + ai1 * b[1] + ai2 * b[2] + ai3 * b[3]
            r[i + 4] = ai0 * b[4] + ai1 * b[5] + ai2 * b[6] + ai3 * b[7]
            r[i + 8] = ai0 * b[8] + ai1 * b[9] + ai2 * b[10] + ai3 * b[11]
            r[i + 12] = ai0 * b[12] + ai1 * b[13] + ai2 * b[14] + ai3 * b[15]
        }
    }

    private fun multiplyMV(m: FloatArray, v: FloatArray): FloatArray {
        return floatArrayOf(
            m[0] * v[0] + m[4] * v[1] + m[8] * v[2] + m[12] * v[3],
            m[1] * v[0] + m[5] * v[1] + m[9] * v[2] + m[13] * v[3],
            m[2] * v[0] + m[6] * v[1] + m[10] * v[2] + m[14] * v[3],
            m[3] * v[0] + m[7] * v[1] + m[11] * v[2] + m[15] * v[3]
        )
    }

    private fun invertM(invOut: FloatArray, m: FloatArray): Boolean {
        val inv = FloatArray(16)
        inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10]
        inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10]
        inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9]
        inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9]

        inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10]
        inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10]
        inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9]
        inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9]

        inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6]
        inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6]
        inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5]
        inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5]

        inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6]
        inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6]
        inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5]
        inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5]

        var det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12]
        if (abs(det) < 1e-8f) return false
        det = 1f / det
        for (i in 0 until 16) invOut[i] = inv[i] * det
        return true
    }
}
