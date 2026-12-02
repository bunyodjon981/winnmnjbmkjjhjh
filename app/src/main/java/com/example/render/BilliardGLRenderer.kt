package com.example.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.data.BallThemeItem
import com.example.data.CueStickItem
import com.example.data.ShopCatalog
import com.example.data.TableThemeItem
import com.example.game.AimGuideResult
import com.example.game.BallState
import com.example.game.BilliardConstants
import com.example.game.GamePhase
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class BilliardGLRenderer : GLSurfaceView.Renderer {

    @Volatile var ballsSnapshot: List<BallState> = emptyList()
    @Volatile var gamePhase: GamePhase = GamePhase.AIMING
    @Volatile var aimAngleRad: Float = 0f
    @Volatile var cuePullback: Float = 0f // 0..1
    @Volatile var showCueStick: Boolean = true
    @Volatile var aimGuide: AimGuideResult? = null
    @Volatile var topDownMode: Boolean = false
    @Volatile var cameraYawOffset: Float = 0f

    @Volatile var ballTheme: BallThemeItem = ShopCatalog.ballThemes.first()
    @Volatile var cueStick: CueStickItem = ShopCatalog.cues.first()
    @Volatile var tableTheme: TableThemeItem = ShopCatalog.tableThemes.first()

    @Volatile private var pendingTexturesRebuild = true

    var onFrameTick: ((Float) -> Unit)? = null

    private var lastFrameNs = 0L

    // GL Programs
    private var litTexProgram = 0
    private var solidProgram = 0

    // Matrices
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val invVpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    // Smooth camera state (landscape default 3/4 view)
    private var camX = -1.18f
    private var camY = 0.56f
    private var camZ = 0.22f
    private var lookX = 0.2f
    private var lookY = 0f
    private var lookZ = 0f
    private var aspectRatio = 1.77f
    private var viewWidth = 1
    private var viewHeight = 1

    // Meshes
    private lateinit var sphereVbo: MeshBuffer
    private lateinit var boxVbo: MeshBuffer
    private lateinit var cylinderVbo: MeshBuffer
    private lateinit var discVbo: MeshBuffer
    private lateinit var planeVbo: MeshBuffer
    private lateinit var ringVbo: MeshBuffer

    // Textures
    private val ballTextures = IntArray(16)
    private var feltTexture = 0
    private var woodTexture = 0
    private var floorTexture = 0

    fun requestTextureRebuild() {
        pendingTexturesRebuild = true
    }

    /** Unprojects screen touch coordinates onto the table plane (Y = BALL_RADIUS). */
    fun screenToTableXZ(screenX: Float, screenY: Float): Pair<Float, Float>? {
        if (viewWidth <= 0 || viewHeight <= 0) return null
        val ndcX = (2f * screenX / viewWidth) - 1f
        val ndcY = 1f - (2f * screenY / viewHeight)

        val inv = FloatArray(16)
        synchronized(invVpMatrix) {
            System.arraycopy(invVpMatrix, 0, inv, 0, 16)
        }

        val nearPoint = FloatArray(4)
        val farPoint = FloatArray(4)
        Matrix.multiplyMV(nearPoint, 0, inv, 0, floatArrayOf(ndcX, ndcY, -1f, 1f), 0)
        Matrix.multiplyMV(farPoint, 0, inv, 0, floatArrayOf(ndcX, ndcY, 1f, 1f), 0)

        if (nearPoint[3] == 0f || farPoint[3] == 0f) return null
        val nx = nearPoint[0] / nearPoint[3]
        val ny = nearPoint[1] / nearPoint[3]
        val nz = nearPoint[2] / nearPoint[3]
        val fx = farPoint[0] / farPoint[3]
        val fy = farPoint[1] / farPoint[3]
        val fz = farPoint[2] / farPoint[3]

        val dy = fy - ny
        if (abs(dy) < 1e-5f) return null
        val t = (BilliardConstants.BALL_RADIUS - ny) / dy
        if (t < 0f) return null
        val wx = nx + (fx - nx) * t
        val wz = nz + (fz - nz) * t
        return wx to wz
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.025f, 0.035f, 0.032f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        litTexProgram = createProgram(LIT_TEX_VS, LIT_TEX_FS)
        solidProgram = createProgram(SOLID_VS, SOLID_FS)

        sphereVbo = buildSphereMesh(stacks = 28, slices = 40)
        boxVbo = buildBoxMesh()
        cylinderVbo = buildCylinderMesh(segments = 24)
        discVbo = buildDiscMesh(segments = 32)
        planeVbo = buildPlaneMesh()
        ringVbo = buildRingMesh(segments = 32, innerRadius = 0.78f, outerRadius = 1.08f)

        GLES20.glGenTextures(16, ballTextures, 0)
        val texArr = IntArray(3)
        GLES20.glGenTextures(3, texArr, 0)
        feltTexture = texArr[0]
        woodTexture = texArr[1]
        floorTexture = texArr[2]
        pendingTexturesRebuild = true
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        aspectRatio = viewWidth.toFloat() / viewHeight.toFloat()
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        val fov = if (aspectRatio >= 1f) 42f else 48f
        Matrix.perspectiveM(projMatrix, 0, fov, aspectRatio, 0.08f, 22f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
        lastFrameNs = now

        onFrameTick?.invoke(dt)

        if (pendingTexturesRebuild) {
            pendingTexturesRebuild = false
            rebuildAllTextures()
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        updateCamera(dt)

        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        synchronized(invVpMatrix) {
            Matrix.invertM(invVpMatrix, 0, vpMatrix, 0)
        }

        drawLoungeEnvironment()
        drawTable()
        drawBallShadows()
        drawBalls()
        if (showCueStick && (gamePhase == GamePhase.AIMING || gamePhase == GamePhase.SHOOTING_ANIM)) {
            drawAimGuide()
            drawCueStick()
        }
    }

    private fun updateCamera(dt: Float) {
        val balls = ballsSnapshot
        val cue = balls.firstOrNull()
        val isPortrait = aspectRatio < 0.95f

        val targetCamX: Float
        val targetCamY: Float
        val targetCamZ: Float
        val targetLookX: Float
        val targetLookY: Float
        val targetLookZ: Float
        var upX = 0f
        var upY = 1f
        var upZ = 0f

        if (topDownMode || gamePhase == GamePhase.BALL_IN_HAND) {
            targetLookX = 0f
            targetLookY = 0f
            targetLookZ = 0f
            if (isPortrait) {
                targetCamX = 0f
                targetCamY = 3.25f
                targetCamZ = 0.02f
                upX = -1f
                upY = 0f
                upZ = 0f
            } else {
                targetCamX = 0f
                targetCamY = 1.98f
                targetCamZ = 0.06f
                upX = 0f
                upY = 0f
                upZ = -1f
            }
        } else if (gamePhase == GamePhase.SIMULATING || cue == null || cue.pocketed) {
            if (isPortrait) {
                targetCamX = -2.25f
                targetCamY = 1.95f
                targetCamZ = 0f
            } else {
                targetCamX = 0f
                targetCamY = 1.38f
                targetCamZ = 1.44f
            }
            targetLookX = 0f
            targetLookY = -0.02f
            targetLookZ = 0f
        } else {
            val viewAngle = aimAngleRad + cameraYawOffset
            val distBehind = if (isPortrait) 1.02f else 0.78f
            val camHeight = if (isPortrait) 0.50f else 0.36f
            targetCamX = (cue.x - cos(viewAngle) * distBehind).coerceIn(-2.25f, 2.25f)
            targetCamZ = (cue.z - sin(viewAngle) * distBehind).coerceIn(-1.55f, 1.55f)
            targetCamY = camHeight

            targetLookX = cue.x + cos(viewAngle) * 0.62f
            targetLookY = 0.015f
            targetLookZ = cue.z + sin(viewAngle) * 0.62f
        }

        val lerp = (dt * 6.8f).coerceIn(0.05f, 0.35f)
        camX += (targetCamX - camX) * lerp
        camY += (targetCamY - camY) * lerp
        camZ += (targetCamZ - camZ) * lerp
        lookX += (targetLookX - lookX) * lerp
        lookY += (targetLookY - lookY) * lerp
        lookZ += (targetLookZ - lookZ) * lerp

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, upX, upY, upZ)
    }

    private fun drawLoungeEnvironment() {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, -0.45f, 0f)
        Matrix.scaleM(modelMatrix, 0, 10f, 1f, 8f)
        drawLitTextured(planeVbo, floorTexture, 0.75f, 0.72f, 0.68f, 16f, 0.12f, isBall = false)

        val legRgb = floatArrayOf(0.14f, 0.07f, 0.04f)
        for ((lx, lz) in listOf(-0.95f to -0.44f, 0.95f to -0.44f, -0.95f to 0.44f, 0.95f to 0.44f)) {
            drawBox(lx, -0.28f, lz, 0.11f, 0.34f, 0.11f, legRgb, 28f, 0.2f, 0)
        }
    }

    private fun drawTable() {
        val hw = BilliardConstants.HALF_W
        val hh = BilliardConstants.HALF_H
        val rt = BilliardConstants.RAIL_THICKNESS
        val ch = BilliardConstants.CUSHION_HEIGHT

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.scaleM(modelMatrix, 0, hw * 2f + 0.05f, 1f, hh * 2f + 0.05f)
        drawLitTextured(planeVbo, feltTexture, 1f, 1f, 1f, 10f, 0.06f, isBall = false)

        val cRgb = hexToRgb(tableTheme.feltCushionHex)
        val cornerGap = 0.095f
        val sideGap = 0.072f
        val halfSegLen = hw - cornerGap - sideGap
        val sideSegLen = (hh - cornerGap) * 2f

        val longCentersX = floatArrayOf(-(sideGap + halfSegLen * 0.5f), sideGap + halfSegLen * 0.5f)
        for (cx in longCentersX) {
            drawBox(cx, ch * 0.45f, -hh - 0.018f, halfSegLen, ch * 0.92f, 0.038f, cRgb, 16f, 0.08f, feltTexture)
            drawBox(cx, ch * 0.45f, hh + 0.018f, halfSegLen, ch * 0.92f, 0.038f, cRgb, 16f, 0.08f, feltTexture)
        }
        drawBox(-hw - 0.018f, ch * 0.45f, 0f, 0.038f, ch * 0.92f, sideSegLen, cRgb, 16f, 0.08f, feltTexture)
        drawBox(hw + 0.018f, ch * 0.45f, 0f, 0.038f, ch * 0.92f, sideSegLen, cRgb, 16f, 0.08f, feltTexture)

        val wRgb = hexToRgb(tableTheme.woodFrameHex)
        val outerW = hw * 2f + rt * 2f
        val outerH = hh * 2f + rt * 2f
        val railY = ch * 0.48f
        val railH = ch * 1.18f
        drawBox(0f, railY, -hh - rt * 0.55f, outerW, railH, rt * 0.74f, wRgb, 64f, 0.32f, woodTexture)
        drawBox(0f, railY, hh + rt * 0.55f, outerW, railH, rt * 0.74f, wRgb, 64f, 0.32f, woodTexture)
        drawBox(-hw - rt * 0.55f, railY, 0f, rt * 0.74f, railH, outerH - rt * 1.4f, wRgb, 64f, 0.32f, woodTexture)
        drawBox(hw + rt * 0.55f, railY, 0f, rt * 0.74f, railH, outerH - rt * 1.4f, wRgb, 64f, 0.32f, woodTexture)

        drawBox(0f, -0.095f, 0f, outerW - 0.05f, 0.18f, outerH - 0.05f, floatArrayOf(0.16f, 0.09f, 0.055f), 28f, 0.18f, 0)

        val mRgb = hexToRgb(tableTheme.metalTrimHex)
        val cornerOffsets = listOf(
            -hw - rt * 0.55f to -hh - rt * 0.55f,
            hw + rt * 0.55f to -hh - rt * 0.55f,
            -hw - rt * 0.55f to hh + rt * 0.55f,
            hw + rt * 0.55f to hh + rt * 0.55f
        )
        for ((cx, cz) in cornerOffsets) {
            drawBox(cx, railY + 0.004f, cz, rt * 0.84f, railH + 0.008f, rt * 0.84f, mRgb, 110f, 0.55f, 0)
        }
        drawBox(0f, railY + 0.004f, -hh - rt * 0.55f, 0.14f, railH + 0.008f, rt * 0.80f, mRgb, 110f, 0.55f, 0)
        drawBox(0f, railY + 0.004f, hh + rt * 0.55f, 0.14f, railH + 0.008f, rt * 0.80f, mRgb, 110f, 0.55f, 0)

        val diamondX = floatArrayOf(-0.84f, -0.56f, -0.28f, 0.28f, 0.56f, 0.84f)
        for (dx in diamondX) {
            drawBox(dx, railY + railH * 0.51f, -hh - rt * 0.55f, 0.016f, 0.004f, 0.016f, mRgb, 96f, 0.5f, 0)
            drawBox(dx, railY + railH * 0.51f, hh + rt * 0.55f, 0.016f, 0.004f, 0.016f, mRgb, 96f, 0.5f, 0)
        }
        val diamondZ = floatArrayOf(-0.28f, 0f, 0.28f)
        for (dz in diamondZ) {
            drawBox(-hw - rt * 0.55f, railY + railH * 0.51f, dz, 0.016f, 0.004f, 0.016f, mRgb, 96f, 0.5f, 0)
            drawBox(hw + rt * 0.55f, railY + railH * 0.51f, dz, 0.016f, 0.004f, 0.016f, mRgb, 96f, 0.5f, 0)
        }

        for (p in BilliardConstants.POCKETS) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, 0.002f, p.z)
            Matrix.scaleM(modelMatrix, 0, p.radius * 0.96f, 1f, p.radius * 0.96f)
            drawSolid(discVbo, 0.015f, 0.015f, 0.018f, 1f)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, 0.003f, p.z)
            Matrix.scaleM(modelMatrix, 0, p.radius * 1.05f, 1f, p.radius * 1.05f)
            drawLitSolid(ringVbo, mRgb[0] * 0.65f, mRgb[1] * 0.65f, mRgb[2] * 0.65f, 80f, 0.45f)
        }
    }

    private fun drawBallShadows() {
        val r = BilliardConstants.BALL_RADIUS
        for (b in ballsSnapshot) {
            if (b.pocketed && b.pocketAnim >= 0.45f) continue
            val alpha = if (b.pocketed) (1f - b.pocketAnim * 2f).coerceIn(0f, 0.48f) else 0.48f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.x + 0.004f, 0.002f, b.z + 0.005f)
            Matrix.scaleM(modelMatrix, 0, r * 1.15f, 1f, r * 1.15f)
            drawSolid(discVbo, 0f, 0f, 0f, alpha * 0.55f)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.x, 0.0024f, b.z)
            Matrix.scaleM(modelMatrix, 0, r * 0.78f, 1f, r * 0.78f)
            drawSolid(discVbo, 0f, 0f, 0f, alpha * 0.72f)
        }
    }

    private fun drawBalls() {
        val r = BilliardConstants.BALL_RADIUS
        val rotMatrix = FloatArray(16)
        for (b in ballsSnapshot) {
            if (b.pocketed && b.pocketAnim >= 1f) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.x, b.y, b.z)
            quatToMatrix(b.qw, b.qx, b.qy, b.qz, rotMatrix)
            val tmp = FloatArray(16)
            Matrix.multiplyMM(tmp, 0, modelMatrix, 0, rotMatrix, 0)
            System.arraycopy(tmp, 0, modelMatrix, 0, 16)
            Matrix.scaleM(modelMatrix, 0, r, r, r)
            val tex = ballTextures.getOrElse(b.id) { ballTextures[0] }
            drawLitTextured(sphereVbo, tex, 1f, 1f, 1f, 128f, 0.62f, isBall = true)
        }
    }

    private fun drawAimGuide() {
        val guide = aimGuide ?: return
        val cue = ballsSnapshot.firstOrNull() ?: return
        if (cue.pocketed) return

        val dx = guide.endX - guide.startX
        val dz = guide.endZ - guide.startZ
        val len = sqrt(dx * dx + dz * dz)
        if (len < 0.01f) return

        val midX = (guide.startX + guide.endX) * 0.5f
        val midZ = (guide.startZ + guide.endZ) * 0.5f
        val angleDeg = (atan2(dz, dx) * 180.0 / PI).toFloat()

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, midX, BilliardConstants.BALL_RADIUS * 0.48f, midZ)
        Matrix.rotateM(modelMatrix, 0, -angleDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, len, 0.0022f, 0.005f)
        drawSolid(boxVbo, 1f, 0.96f, 0.78f, 0.85f)

        val r = BilliardConstants.BALL_RADIUS
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, guide.endX, 0.004f, guide.endZ)
        Matrix.scaleM(modelMatrix, 0, r, 1f, r)
        drawSolid(ringVbo, 1f, 0.95f, 0.65f, 0.72f)

        if (guide.hasTargetDir) {
            val tLen = 0.24f
            val tx = guide.endX + guide.targetDirX * (r * 2f + tLen * 0.5f)
            val tz = guide.endZ + guide.targetDirZ * (r * 2f + tLen * 0.5f)
            val tDeg = (atan2(guide.targetDirZ, guide.targetDirX) * 180.0 / PI).toFloat()
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tx, BilliardConstants.BALL_RADIUS * 0.48f, tz)
            Matrix.rotateM(modelMatrix, 0, -tDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, tLen, 0.0022f, 0.0055f)
            drawSolid(boxVbo, 0.22f, 0.94f, 0.65f, 0.9f)
        }
    }

    private fun drawCueStick() {
        val cue = ballsSnapshot.firstOrNull() ?: return
        if (cue.pocketed) return

        val dirX = cos(aimAngleRad)
        val dirZ = sin(aimAngleRad)
        val angleDeg = (aimAngleRad * 180.0 / PI).toFloat()

        val pullbackDist = 0.048f + cuePullback * 0.28f
        val shaftLen = 0.65f
        val buttLen = 0.52f

        val shaftRgb = hexToRgb(cueStick.shaftColorHex)
        val buttRgb = hexToRgb(cueStick.buttColorHex)
        val accentRgb = hexToRgb(cueStick.accentColorHex)

        fun drawCueSegment(distFromBall: Float, length: Float, radius: Float, rgb: FloatArray, shininess: Float) {
            val elevRad = 0.11f
            val centerDist = pullbackDist + distFromBall + length * 0.5f
            val cx = cue.x - dirX * centerDist * cos(elevRad)
            val cy = BilliardConstants.BALL_RADIUS + sin(elevRad) * centerDist
            val cz = cue.z - dirZ * centerDist * cos(elevRad)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cx, cy, cz)
            Matrix.rotateM(modelMatrix, 0, -angleDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -6.3f, 0f, 0f, 1f)
            Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, radius, length, radius)
            drawLitSolid(cylinderVbo, rgb[0], rgb[1], rgb[2], shininess, 0.4f)
        }

        drawCueSegment(0.00f, 0.012f, 0.0062f, floatArrayOf(0.16f, 0.52f, 0.88f), 20f)
        drawCueSegment(0.012f, 0.022f, 0.0065f, floatArrayOf(0.96f, 0.94f, 0.88f), 60f)
        drawCueSegment(0.034f, shaftLen, 0.0085f, shaftRgb, 55f)
        drawCueSegment(0.034f + shaftLen, 0.026f, 0.0112f, accentRgb, 110f)
        drawCueSegment(0.060f + shaftLen, buttLen, 0.0135f, buttRgb, 72f)
    }

    private fun drawBox(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        rgb: FloatArray, shininess: Float, specStrength: Float, texId: Int
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        if (texId != 0) {
            drawLitTextured(boxVbo, texId, rgb[0], rgb[1], rgb[2], shininess, specStrength, isBall = false)
        } else {
            drawLitSolid(boxVbo, rgb[0], rgb[1], rgb[2], shininess, specStrength)
        }
    }

    private fun drawLitTextured(
        mesh: MeshBuffer, texId: Int,
        r: Float, g: Float, b: Float, shininess: Float, specStrength: Float, isBall: Boolean
    ) {
        GLES20.glUseProgram(litTexProgram)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(litTexProgram, "uMVP"), 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(litTexProgram, "uModel"), 1, false, modelMatrix, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(litTexProgram, "uTint"), r, g, b)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(litTexProgram, "uCamPos"), camX, camY, camZ)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(litTexProgram, "uShininess"), shininess)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(litTexProgram, "uSpecStrength"), specStrength)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(litTexProgram, "uUseTex"), 1)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(litTexProgram, "uIsBall"), if (isBall) 1 else 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(litTexProgram, "uTex"), 0)

        bindAndDrawMesh(litTexProgram, mesh)
    }

    private fun drawLitSolid(
        mesh: MeshBuffer, r: Float, g: Float, b: Float, shininess: Float, specStrength: Float
    ) {
        GLES20.glUseProgram(litTexProgram)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(litTexProgram, "uMVP"), 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(litTexProgram, "uModel"), 1, false, modelMatrix, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(litTexProgram, "uTint"), r, g, b)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(litTexProgram, "uCamPos"), camX, camY, camZ)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(litTexProgram, "uShininess"), shininess)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(litTexProgram, "uSpecStrength"), specStrength)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(litTexProgram, "uUseTex"), 0)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(litTexProgram, "uIsBall"), 0)

        bindAndDrawMesh(litTexProgram, mesh)
    }

    private fun drawSolid(mesh: MeshBuffer, r: Float, g: Float, b: Float, alpha: Float) {
        GLES20.glUseProgram(solidProgram)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(solidProgram, "uMVP"), 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(solidProgram, "uColor"), r, g, b, alpha)
        bindAndDrawMesh(solidProgram, mesh)
    }

    private fun bindAndDrawMesh(program: Int, mesh: MeshBuffer) {
        val posLoc = GLES20.glGetAttribLocation(program, "aPos")
        val normLoc = GLES20.glGetAttribLocation(program, "aNormal")
        val uvLoc = GLES20.glGetAttribLocation(program, "aTexCoord")

        if (posLoc >= 0) {
            mesh.vertexBuffer.position(0)
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 32, mesh.vertexBuffer)
        }
        if (normLoc >= 0) {
            mesh.vertexBuffer.position(3)
            GLES20.glEnableVertexAttribArray(normLoc)
            GLES20.glVertexAttribPointer(normLoc, 3, GLES20.GL_FLOAT, false, 32, mesh.vertexBuffer)
        }
        if (uvLoc >= 0) {
            mesh.vertexBuffer.position(6)
            GLES20.glEnableVertexAttribArray(uvLoc)
            GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 32, mesh.vertexBuffer)
        }

        mesh.indexBuffer.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.indexCount, GLES20.GL_UNSIGNED_SHORT, mesh.indexBuffer)

        if (posLoc >= 0) GLES20.glDisableVertexAttribArray(posLoc)
        if (normLoc >= 0) GLES20.glDisableVertexAttribArray(normLoc)
        if (uvLoc >= 0) GLES20.glDisableVertexAttribArray(uvLoc)
    }

    private fun rebuildAllTextures() {
        val bt = ballTheme
        for (id in 0..15) {
            val bmp = createBallTextureBitmap(id, bt)
            uploadTexture(ballTextures[id], bmp)
            bmp.recycle()
        }
        val feltBmp = createFeltTextureBitmap(tableTheme.feltMainHex)
        uploadTexture(feltTexture, feltBmp)
        feltBmp.recycle()

        val woodBmp = createWoodTextureBitmap()
        uploadTexture(woodTexture, woodBmp)
        woodBmp.recycle()

        val floorBmp = createFloorTextureBitmap()
        uploadTexture(floorTexture, floorBmp)
        floorBmp.recycle()
    }

    private fun uploadTexture(texId: Int, bmp: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
    }

    private fun createBallTextureBitmap(id: Int, theme: BallThemeItem): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (id == 0) {
            canvas.drawColor(theme.cueBallHex)
            paint.color = 0xFFD92626.toInt()
            canvas.drawCircle(size * 0.25f, size * 0.5f, 10f, paint)
            canvas.drawCircle(size * 0.75f, size * 0.5f, 10f, paint)
            return bmp
        }

        val ballColor = when (id) {
            8 -> theme.eightBallHex
            in 1..7 -> theme.groupColorsHex[(id - 1) % theme.groupColorsHex.size]
            else -> theme.groupColorsHex[(id - 9) % theme.groupColorsHex.size]
        }

        if (id in 9..15) {
            canvas.drawColor(theme.cueBallHex)
            paint.color = ballColor
            canvas.drawRect(0f, size * 0.24f, size.toFloat(), size * 0.76f, paint)
        } else {
            canvas.drawColor(ballColor)
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111111.toInt()
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textBounds = Rect()
        val label = id.toString()
        textPaint.getTextBounds(label, 0, label.length, textBounds)
        val yOffset = textBounds.height() / 2f

        for (uCenter in floatArrayOf(0.25f, 0.75f)) {
            val cx = size * uCenter
            val cy = size * 0.5f
            paint.color = 0xFFFDFBF5.toInt()
            canvas.drawCircle(cx, cy, 32f, paint)
            canvas.drawText(label, cx, cy + yOffset, textPaint)
        }
        return bmp
    }

    private fun createFeltTextureBitmap(baseColor: Int): Bitmap {
        val w = 256
        val h = 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(baseColor)

        val paint = Paint()
        val rng = Random(42)
        for (i in 0 until 2600) {
            paint.color = if (rng.nextBoolean()) 0x10FFFFFF else 0x14000000
            val px = rng.nextFloat() * w
            val py = rng.nextFloat() * h
            canvas.drawRect(px, py, px + 2f, py + 1.5f, paint)
        }
        paint.color = 0x38FFFFFF
        paint.strokeWidth = 1.5f
        canvas.drawLine(w * 0.24f, 4f, w * 0.24f, h - 4f, paint)
        canvas.drawCircle(w * 0.73f, h * 0.5f, 2.5f, paint)
        canvas.drawCircle(w * 0.24f, h * 0.5f, 2.0f, paint)
        return bmp
    }

    private fun createWoodTextureBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFFFFFFFF.toInt())
        val paint = Paint()
        val rng = Random(99)
        for (y in 0 until size step 2) {
            val alpha = rng.nextInt(14, 40)
            paint.color = (alpha shl 24)
            canvas.drawRect(0f, y.toFloat(), size.toFloat(), y + 1.5f, paint)
        }
        return bmp
    }

    private fun createFloorTextureBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF141816.toInt())
        val paint = Paint().apply {
            color = 0xFF1E2421.toInt()
            strokeWidth = 2f
        }
        for (i in 0..size step 32) {
            canvas.drawLine(i.toFloat(), 0f, i.toFloat(), size.toFloat(), paint)
            canvas.drawLine(0f, i.toFloat(), size.toFloat(), i.toFloat(), paint)
        }
        return bmp
    }

    private fun quatToMatrix(w: Float, x: Float, y: Float, z: Float, m: FloatArray) {
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z

        m[0] = 1f - 2f * (yy + zz); m[4] = 2f * (xy - wz);      m[8] = 2f * (xz + wy);       m[12] = 0f
        m[1] = 2f * (xy + wz);      m[5] = 1f - 2f * (xx + zz); m[9] = 2f * (yz - wx);       m[13] = 0f
        m[2] = 2f * (xz - wy);      m[6] = 2f * (yz + wx);      m[10] = 1f - 2f * (xx + yy); m[14] = 0f
        m[3] = 0f;                  m[7] = 0f;                  m[11] = 0f;                  m[15] = 1f
    }

    private fun hexToRgb(hex: Int): FloatArray {
        val r = ((hex shr 16) and 0xFF) / 255f
        val g = ((hex shr 8) and 0xFF) / 255f
        val b = (hex and 0xFF) / 255f
        return floatArrayOf(r, g, b)
    }

    private class MeshBuffer(val vertexBuffer: FloatBuffer, val indexBuffer: ShortBuffer, val indexCount: Int)

    private fun makeMesh(verts: FloatArray, indices: ShortArray): MeshBuffer {
        val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(verts).position(0)
        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        return MeshBuffer(vb, ib, indices.size)
    }

    private fun buildSphereMesh(stacks: Int, slices: Int): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat()
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * (2f * PI.toFloat())
                val x = cos(theta) * sin(phi)
                val y = cos(phi)
                val z = sin(theta) * sin(phi)
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(u); verts.add(v)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(d); inds.add(b)
                inds.add(d); inds.add(c); inds.add(b)
            }
        }
        return makeMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun buildPlaneMesh(): MeshBuffer {
        val v = floatArrayOf(
            -0.5f, 0f, -0.5f, 0f, 1f, 0f, 0f, 0f,
            0.5f, 0f, -0.5f, 0f, 1f, 0f, 1f, 0f,
            0.5f, 0f, 0.5f, 0f, 1f, 0f, 1f, 1f,
            -0.5f, 0f, 0.5f, 0f, 1f, 0f, 0f, 1f
        )
        val idx = shortArrayOf(0, 3, 2, 0, 2, 1)
        return makeMesh(v, idx)
    }

    private fun buildDiscMesh(segments: Int): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        verts.addAll(listOf(0f, 0f, 0f, 0f, 1f, 0f, 0.5f, 0.5f))
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val x = cos(ang)
            val z = sin(ang)
            verts.addAll(listOf(x, 0f, z, 0f, 1f, 0f, 0.5f + x * 0.5f, 0.5f + z * 0.5f))
        }
        for (i in 1..segments) {
            inds.add(0); inds.add((i + 1).toShort()); inds.add(i.toShort())
        }
        return makeMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun buildRingMesh(segments: Int, innerRadius: Float, outerRadius: Float): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val cx = cos(ang)
            val cz = sin(ang)
            verts.addAll(listOf(cx * innerRadius, 0f, cz * innerRadius, 0f, 1f, 0f, 0f, 0f))
            verts.addAll(listOf(cx * outerRadius, 0f, cz * outerRadius, 0f, 1f, 0f, 1f, 1f))
        }
        for (i in 0 until segments) {
            val i0 = (i * 2).toShort()
            val o0 = (i * 2 + 1).toShort()
            val i1 = (i * 2 + 2).toShort()
            val o1 = (i * 2 + 3).toShort()
            inds.add(i0); inds.add(i1); inds.add(o0)
            inds.add(o0); inds.add(i1); inds.add(o1)
        }
        return makeMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun buildBoxMesh(): MeshBuffer {
        val h = 0.5f
        val v = floatArrayOf(
            -h, -h, h, 0f, 0f, 1f, 0f, 1f,
            h, -h, h, 0f, 0f, 1f, 1f, 1f,
            h, h, h, 0f, 0f, 1f, 1f, 0f,
            -h, h, h, 0f, 0f, 1f, 0f, 0f,

            h, -h, -h, 0f, 0f, -1f, 0f, 1f,
            -h, -h, -h, 0f, 0f, -1f, 1f, 1f,
            -h, h, -h, 0f, 0f, -1f, 1f, 0f,
            h, h, -h, 0f, 0f, -1f, 0f, 0f,

            -h, h, h, 0f, 1f, 0f, 0f, 1f,
            h, h, h, 0f, 1f, 0f, 1f, 1f,
            h, h, -h, 0f, 1f, 0f, 1f, 0f,
            -h, h, -h, 0f, 1f, 0f, 0f, 0f,

            -h, -h, -h, 0f, -1f, 0f, 0f, 1f,
            h, -h, -h, 0f, -1f, 0f, 1f, 1f,
            h, -h, h, 0f, -1f, 0f, 1f, 0f,
            -h, -h, h, 0f, -1f, 0f, 0f, 0f,

            h, -h, h, 1f, 0f, 0f, 0f, 1f,
            h, -h, -h, 1f, 0f, 0f, 1f, 1f,
            h, h, -h, 1f, 0f, 0f, 1f, 0f,
            h, h, h, 1f, 0f, 0f, 0f, 0f,

            -h, -h, -h, -1f, 0f, 0f, 0f, 1f,
            -h, -h, h, -1f, 0f, 0f, 1f, 1f,
            -h, h, h, -1f, 0f, 0f, 1f, 0f,
            -h, h, -h, -1f, 0f, 0f, 0f, 0f
        )
        val idx = ShortArray(36)
        for (f in 0 until 6) {
            val base = (f * 4).toShort()
            idx[f * 6 + 0] = base
            idx[f * 6 + 1] = (base + 1).toShort()
            idx[f * 6 + 2] = (base + 2).toShort()
            idx[f * 6 + 3] = base
            idx[f * 6 + 4] = (base + 2).toShort()
            idx[f * 6 + 5] = (base + 3).toShort()
        }
        return makeMesh(v, idx)
    }

    private fun buildCylinderMesh(segments: Int): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val x = cos(ang)
            val z = sin(ang)
            verts.addAll(listOf(x, -0.5f, z, x, 0f, z, i.toFloat() / segments, 0f))
            verts.addAll(listOf(x, 0.5f, z, x, 0f, z, i.toFloat() / segments, 1f))
        }
        for (i in 0 until segments) {
            val b0 = (i * 2).toShort()
            val t0 = (i * 2 + 1).toShort()
            val b1 = (i * 2 + 2).toShort()
            val t1 = (i * 2 + 3).toShort()
            inds.add(b0); inds.add(t0); inds.add(b1)
            inds.add(t0); inds.add(t1); inds.add(b1)
        }
        return makeMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun createProgram(vsCode: String, fsCode: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsCode)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsCode)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glBindAttribLocation(prog, 0, "aPos")
        GLES20.glBindAttribLocation(prog, 1, "aNormal")
        GLES20.glBindAttribLocation(prog, 2, "aTexCoord")
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val LIT_TEX_VS = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            uniform mat4 uMVP;
            uniform mat4 uModel;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUV;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal;
                vUV = aTexCoord;
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """

        private const val LIT_TEX_FS = """
            precision mediump float;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUV;
            uniform sampler2D uTex;
            uniform int uUseTex;
            uniform int uIsBall;
            uniform vec3 uTint;
            uniform vec3 uCamPos;
            uniform float uShininess;
            uniform float uSpecStrength;
            void main() {
                vec3 texColor = (uUseTex == 1) ? texture2D(uTex, vUV).rgb : vec3(1.0);
                vec3 baseColor = texColor * uTint;
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uCamPos - vWorldPos);

                vec3 L1 = normalize(vec3(-0.42, 2.2, 0.15) - vWorldPos);
                vec3 L2 = normalize(vec3(0.42, 2.2, -0.15) - vWorldPos);

                float diff1 = max(dot(N, L1), 0.0);
                float diff2 = max(dot(N, L2), 0.0);

                vec3 H1 = normalize(L1 + V);
                vec3 H2 = normalize(L2 + V);
                float spec1 = pow(max(dot(N, H1), 0.0001), uShininess) * uSpecStrength;
                float spec2 = pow(max(dot(N, H2), 0.0001), uShininess) * uSpecStrength * 0.75;

                float distCenter = length(vWorldPos.xz * vec2(0.75, 1.1));
                float lampCone = clamp(1.12 - distCenter * 0.28, 0.42, 1.08);

                float ndotv = clamp(dot(N, V), 0.0, 0.9999);
                float fresnel = pow(max(1.0 - ndotv, 0.0001), 3.2) * (uIsBall == 1 ? 0.24 : 0.10) * uSpecStrength;
                vec3 ambient = baseColor * (uIsBall == 1 ? 0.34 : 0.32) * lampCone;
                vec3 diffuse = baseColor * (diff1 * 0.56 + diff2 * 0.44) * lampCone;
                vec3 specColor = vec3(1.0, 0.98, 0.93) * (spec1 + spec2);

                gl_FragColor = vec4(ambient + diffuse + specColor + vec3(fresnel), 1.0);
            }
        """

        private const val SOLID_VS = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            uniform mat4 uMVP;
            void main() {
                gl_Position = uMVP * vec4(aPos, 1.0);
            }
        """

        private const val SOLID_FS = """
            precision mediump float;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = uColor;
            }
        """
    }
}
