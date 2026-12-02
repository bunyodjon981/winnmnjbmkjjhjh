package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ShopCatalog
import com.example.data.UserProfileState
import com.example.data.toComposeColor
import com.example.game.AimGuideResult
import com.example.game.BallGroup
import com.example.game.BallState
import com.example.game.GameMode
import com.example.game.GamePhase
import com.example.game.GameUiState
import com.example.render.BilliardGLViewport
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBright
import com.example.ui.theme.IvoryText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OutfitFamily
import com.example.ui.theme.VoidBlack
import kotlin.math.hypot

@Composable
fun Game3DScreen(
    gameUi: GameUiState,
    userProfile: UserProfileState,
    balls: List<BallState>,
    aimAngleRad: Float,
    cuePullback: Float,
    aimGuide: AimGuideResult?,
    onFrameTick: (Float) -> Unit,
    onAimDelta: (Float) -> Unit,
    onPowerDrag: (Float) -> Unit,
    onPowerRelease: () -> Unit,
    onPlaceCueBall: (Float, Float) -> Unit,
    onConfirmCueBall: () -> Unit,
    onToggleCamera: () -> Unit,
    onSetSpin: (Float, Float) -> Unit,
    onReplayBot: () -> Unit,
    onExitToMenu: () -> Unit
) {
    var showExitConfirm by remember { mutableStateOf(false) }

    BackHandler {
        if (gameUi.phase == GamePhase.GAME_OVER) {
            onExitToMenu()
        } else {
            showExitConfirm = true
        }
    }

    val ballTheme = remember(userProfile.equippedBallThemeId) {
        ShopCatalog.ballThemeById(userProfile.equippedBallThemeId)
    }
    val cueStick = remember(userProfile.equippedCueId) {
        ShopCatalog.cueById(userProfile.equippedCueId)
    }
    val tableTheme = remember(userProfile.equippedTableId) {
        ShopCatalog.tableThemeById(userProfile.equippedTableId)
    }

    val activePlayer = gameUi.players.getOrNull(gameUi.currentTurnIndex)
    val isMyTurn = activePlayer != null && activePlayer.id == gameUi.localPlayerId && !activePlayer.isBot
    val showCue = gameUi.phase == GamePhase.AIMING || gameUi.phase == GamePhase.SHOOTING_ANIM

    Box(modifier = Modifier.fillMaxSize()) {
        // Real 3D OpenGL ES 2.0 Billiard Environment
        BilliardGLViewport(
            modifier = Modifier.fillMaxSize(),
            balls = balls,
            gamePhase = gameUi.phase,
            aimAngleRad = aimAngleRad,
            cuePullback = cuePullback,
            showCueStick = showCue,
            aimGuide = aimGuide,
            topDownMode = gameUi.topDownCamera,
            ballTheme = ballTheme,
            cueStick = cueStick,
            tableTheme = tableTheme,
            canInteract = isMyTurn,
            onFrameTick = onFrameTick,
            onAimDelta = onAimDelta,
            onPlaceCueBall = onPlaceCueBall
        )

        // Landscape HUD Overlay respecting safe cutouts/bars
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            // Top Scoreboard & Turn Indicator Panel
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .testTag("top_scoreboard_panel"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = VoidBlack.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        onClick = { showExitConfirm = true },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("game_exit_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ExitToApp,
                                contentDescription = "Chiqish",
                                tint = IvoryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Main Scoreboard & Turn Panel
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VoidBlack.copy(alpha = 0.80f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (gameUi.players.size == 2) {
                            val p1 = gameUi.players[0]
                            val p2 = gameUi.players[1]
                            val p1Active = gameUi.currentTurnIndex == 0
                            val p2Active = gameUi.currentTurnIndex == 1
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Left Player (Player 1)
                                ScoreboardPlayerSide(
                                    name = p1.name,
                                    score = p1.score,
                                    group = p1.group,
                                    pocketed = p1.pocketedCount,
                                    isActive = p1Active,
                                    alignEnd = false,
                                    modifier = Modifier.weight(1f)
                                )

                                // Center Turn Pill
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = CardSurfaceElevated,
                                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.65f)),
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = if (p1Active) "◀ NAVBAT" else "NAVBAT ▶",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = GoldBright,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }

                                // Right Player (Player 2)
                                ScoreboardPlayerSide(
                                    name = p2.name,
                                    score = p2.score,
                                    group = p2.group,
                                    pocketed = p2.pocketedCount,
                                    isActive = p2Active,
                                    alignEnd = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            // 3 to 6 Players Turn & Score Strip
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                itemsIndexed(gameUi.players) { idx, player ->
                                    val isActive = idx == gameUi.currentTurnIndex
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isActive) CardSurfaceElevated else CardSurface.copy(alpha = 0.72f),
                                        border = BorderStroke(
                                            width = if (isActive) 1.5.dp else 1.dp,
                                            color = if (isActive) GoldBright else BorderSubtle
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isActive) EmeraldPrimary else Color(0xFF4A5F57))
                                            )
                                            Column {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Text(
                                                        text = player.name,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = if (isActive) GoldBright else IvoryText,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (isActive) {
                                                        Text(
                                                            text = "NAVBAT",
                                                            fontFamily = JetBrainsMonoFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 9.sp,
                                                            color = VoidBlack,
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(4.dp))
                                                                .background(GoldBright)
                                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "${player.score} ball • ${player.pocketedCount} toʻp",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isActive) EmeraldPrimary else Color(0xFFB6C7C0)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VoidBlack.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        onClick = onToggleCamera,
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("camera_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.Cameraswitch, contentDescription = "Kamera", tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (gameUi.topDownCamera) "Yuqoridan" else "3D",
                                style = MaterialTheme.typography.labelLarge,
                                color = IvoryText
                            )
                        }
                    }
                }

                if (gameUi.bannerMessage.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = VoidBlack.copy(alpha = 0.74f),
                        border = BorderStroke(1.dp, if (isMyTurn) EmeraldPrimary.copy(0.65f) else BorderSubtle),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = gameUi.bannerMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvoryText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Right-side Power Pull Bar
            if (isMyTurn && gameUi.phase == GamePhase.AIMING) {
                PowerPullControl(
                    pullback = cuePullback,
                    onPowerDrag = onPowerDrag,
                    onPowerRelease = onPowerRelease,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .testTag("power_slider")
                )
            }

            // Bottom-left Spin selector (when aiming)
            if (isMyTurn && gameUi.phase == GamePhase.AIMING) {
                CueSpinSelector(
                    spinX = gameUi.spinX,
                    spinY = gameUi.spinY,
                    onSpinChange = onSetSpin,
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }

            // Ball-in-Hand Confirmation Bar
            if (isMyTurn && gameUi.phase == GamePhase.BALL_IN_HAND) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardSurfaceElevated.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, EmeraldPrimary),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Oq toʻpni stolga bosib joylashtiring",
                            style = MaterialTheme.typography.bodyMedium,
                            color = IvoryText
                        )
                        Button(
                            onClick = onConfirmCueBall,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = VoidBlack),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("confirm_ball_in_hand")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tayyor")
                        }
                    }
                }
            } else if (gameUi.pocketedBallIds.isNotEmpty()) {
                // Pocketed balls tray at bottom center
                Surface(
                    shape = RoundedCornerShape(50),
                    color = VoidBlack.copy(alpha = 0.68f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        gameUi.pocketedBallIds.takeLast(10).forEach { id ->
                            val c = when (id) {
                                8 -> ballTheme.eightBallHex
                                in 1..7 -> ballTheme.groupColorsHex[(id - 1) % ballTheme.groupColorsHex.size]
                                else -> ballTheme.groupColorsHex[(id - 9) % ballTheme.groupColorsHex.size]
                            }.toComposeColor()
                            Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                            )
                        }
                    }
                }
            }
        }

        // Game Over Overlay
        if (gameUi.phase == GamePhase.GAME_OVER && gameUi.winnerName != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VoidBlack.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurfaceElevated),
                    border = BorderStroke(1.5.dp, GoldAccent),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(0.62f)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = GoldBright,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "${gameUi.winnerName} GʻOLIB!",
                            fontFamily = OutfitFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = IvoryText
                        )
                        Text(
                            text = gameUi.winnerReason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB6C7C0)
                        )
                        if (gameUi.rewardEarned > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = GoldAccent.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, GoldAccent)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.MonetizationOn, contentDescription = null, tint = GoldBright)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "+${gameUi.rewardEarned} tanga!",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = GoldBright
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExitToMenu,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Menyu", color = IvoryText)
                            }
                            if (gameUi.mode == GameMode.BOT) {
                                Button(
                                    onClick = onReplayBot,
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = VoidBlack),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Qayta oʻynash", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Exit Confirmation Overlay
        if (showExitConfirm) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VoidBlack.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurfaceElevated),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(0.54f)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Oʻyindan chiqasizmi?", style = MaterialTheme.typography.headlineMedium, color = IvoryText)
                        Text(
                            "Joriy oʻyin toʻxtatiladi va bosh menyuga qaytasiz.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB6C7C0)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showExitConfirm = false },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Davom etish", color = IvoryText)
                            }
                            Button(
                                onClick = {
                                    showExitConfirm = false
                                    onExitToMenu()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonError, contentColor = IvoryText),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Chiqish")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerPullControl(
    pullback: Float,
    onPowerDrag: (Float) -> Unit,
    onPowerRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val percent = (pullback.coerceIn(0f, 1f) * 100).toInt()

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = VoidBlack.copy(alpha = 0.80f),
        border = BorderStroke(1.dp, if (percent > 5) GoldBright.copy(0.75f) else BorderSubtle),
        modifier = modifier
            .width(62.dp)
            .height(204.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val p = ((offset.y - 28f) / (size.height - 40f)).coerceIn(0f, 1f)
                        onPowerDrag(p)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val p = ((change.position.y - 28f) / (size.height - 40f)).coerceIn(0f, 1f)
                        onPowerDrag(p)
                    },
                    onDragEnd = {
                        onPowerRelease()
                    },
                    onDragCancel = {
                        onPowerDrag(0f)
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (percent > 0) "$percent%" else "KUCH",
                style = MaterialTheme.typography.labelMedium,
                color = GoldBright,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRoundRect(
                        color = CardSurface,
                        cornerRadius = CornerRadius(16f, 16f)
                    )
                    val active = pullback.coerceIn(0f, 1f)
                    if (active > 0.02f) {
                        val fillH = size.height * active
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(EmeraldPrimary, GoldBright, CrimsonError)
                            ),
                            topLeft = Offset(0f, 0f),
                            size = Size(size.width, fillH),
                            cornerRadius = CornerRadius(16f, 16f)
                        )
                    }
                    val handleY = (size.height * active).coerceIn(10f, size.height - 10f)
                    drawCircle(
                        color = IvoryText,
                        radius = 11f,
                        center = Offset(size.width / 2f, handleY)
                    )
                }
            }
        }
    }
}

@Composable
private fun CueSpinSelector(
    spinX: Float,
    spinY: Float,
    onSpinChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = VoidBlack.copy(alpha = 0.74f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.size(66.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(7.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = size.width / 2f
                        val nx = ((offset.x - cx) / r).coerceIn(-0.85f, 0.85f)
                        val ny = (-(offset.y - cy) / r).coerceIn(-0.85f, 0.85f)
                        val mag = hypot(nx, ny)
                        if (mag > 0.85f) {
                            onSpinChange(nx / mag * 0.85f, ny / mag * 0.85f)
                        } else {
                            onSpinChange(nx, ny)
                        }
                    }
                }
        ) {
            val r = size.minDimension / 2f
            drawCircle(color = Color(0xFFF5F2E8), radius = r)
            drawCircle(color = Color.Black.copy(alpha = 0.15f), radius = r * 0.45f)
            val px = center.x + spinX * r * 0.78f
            val py = center.y - spinY * r * 0.78f
            drawCircle(color = CrimsonError, radius = 5.5.dp.toPx(), center = Offset(px, py))
        }
    }
}

@Composable
private fun ScoreboardPlayerSide(
    name: String,
    score: Int,
    group: BallGroup,
    pocketed: Int,
    isActive: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val groupText = when (group) {
        BallGroup.NONE -> "Ochiq stol"
        BallGroup.SOLIDS -> "1-7 • $pocketed toʻp"
        BallGroup.STRIPES -> "9-15 • $pocketed toʻp"
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        if (!alignEnd) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isActive) EmeraldPrimary else Color(0xFF42544D))
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActive) GoldBright else IvoryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = groupText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.sp,
                    color = Color(0xFFA7BCB4),
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isActive) EmeraldPrimary.copy(alpha = 0.22f) else CardSurface,
                border = BorderStroke(1.dp, if (isActive) EmeraldPrimary else BorderSubtle)
            ) {
                Text(
                    text = "$score",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (isActive) EmeraldPrimary else IvoryText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        } else {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isActive) EmeraldPrimary.copy(alpha = 0.22f) else CardSurface,
                border = BorderStroke(1.dp, if (isActive) EmeraldPrimary else BorderSubtle)
            ) {
                Text(
                    text = "$score",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (isActive) EmeraldPrimary else IvoryText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f, fill = false),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActive) GoldBright else IvoryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = groupText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.sp,
                    color = Color(0xFFA7BCB4),
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isActive) EmeraldPrimary else Color(0xFF42544D))
            )
        }
    }
}

