package com.example.render

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.BallThemeItem
import com.example.data.CueStickItem
import com.example.data.TableThemeItem
import com.example.game.AimGuideResult
import com.example.game.BallState
import com.example.game.GamePhase

@SuppressLint("ClickableViewAccessibility")
@Composable
fun BilliardGLViewport(
    modifier: Modifier = Modifier,
    balls: List<BallState>,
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
    onFrameTick: (Float) -> Unit,
    onAimDelta: (Float) -> Unit,
    onPlaceCueBall: (Float, Float) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember { BilliardGLRenderer() }
    val glView = remember(context) {
        createBilliardGLView(context, renderer)
    }

    SideEffect {
        renderer.ballsSnapshot = balls
        renderer.gamePhase = gamePhase
        renderer.aimAngleRad = aimAngleRad
        renderer.cuePullback = cuePullback
        renderer.showCueStick = showCueStick
        renderer.aimGuide = aimGuide
        renderer.topDownMode = topDownMode
        renderer.cueStick = cueStick
        renderer.onFrameTick = onFrameTick
    }

    LaunchedEffect(ballTheme, tableTheme) {
        renderer.ballTheme = ballTheme
        renderer.tableTheme = tableTheme
        renderer.requestTextureRebuild()
    }

    DisposableEffect(glView, canInteract, gamePhase, onAimDelta, onPlaceCueBall) {
        var lastX = 0f
        var lastY = 0f
        glView.setOnTouchListener { _, event ->
            if (!canInteract) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                    if (gamePhase == GamePhase.BALL_IN_HAND) {
                        renderer.screenToTableXZ(event.x, event.y)?.let { (wx, wz) ->
                            onPlaceCueBall(wx, wz)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    if (gamePhase == GamePhase.BALL_IN_HAND) {
                        renderer.screenToTableXZ(event.x, event.y)?.let { (wx, wz) ->
                            onPlaceCueBall(wx, wz)
                        }
                    } else if (gamePhase == GamePhase.AIMING) {
                        val delta = (dx * 0.0042f) + (dy * 0.0012f)
                        onAimDelta(delta)
                    }
                    true
                }
                else -> false
            }
        }
        onDispose { glView.setOnTouchListener(null) }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}

private fun createBilliardGLView(context: Context, renderer: BilliardGLRenderer): GLSurfaceView {
    return GLSurfaceView(context).apply {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(true)
        setRenderer(renderer)
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }
}
