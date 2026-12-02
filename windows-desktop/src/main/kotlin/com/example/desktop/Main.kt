package com.example.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.game.AppScreen
import com.example.game.BilliardDesktopController
import com.example.ui.screens.Game3DScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.screens.PlayModeSelectScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShopScreen
import com.example.ui.screens.WifiClientLobbyScreen
import com.example.ui.screens.WifiHostLobbyScreen
import com.example.ui.screens.WifiRoleSelectScreen
import com.example.ui.theme.BilliardTheme
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.IvoryText
import javax.imageio.ImageIO

private fun loadWindowIconPainter(): BitmapPainter? = runCatching {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("app_icon.jpg")
        ?: object {}.javaClass.classLoader.getResourceAsStream("app_icon.jpg")
        ?: return null
    stream.use { s -> ImageIO.read(s)?.toComposeImageBitmap()?.let { BitmapPainter(it) } }
}.getOrNull()

fun main() = application {
    val windowState = rememberWindowState(
        size = DpSize(1280.dp, 720.dp),
        position = WindowPosition.Aligned(Alignment.Center)
    )
    val iconPainter = remember { loadWindowIconPainter() }
    val controller = remember { BilliardDesktopController() }

    DisposableEffect(Unit) {
        onDispose { controller.dispose() }
    }

    Window(
        onCloseRequest = {
            controller.dispose()
            exitApplication()
        },
        state = windowState,
        title = "Billiard 3D",
        icon = iconPainter
    ) {
        BilliardTheme {
            BilliardDesktopAppRoot(controller)
        }
    }
}

@Composable
fun BilliardDesktopAppRoot(controller: BilliardDesktopController) {
    val currentScreen by controller.currentScreen.collectAsState()
    val userProfile by controller.userProfile.collectAsState()
    val lobbyState by controller.lobbyState.collectAsState()
    val gameUi by controller.gameUi.collectAsState()
    val toastMessage by controller.toastMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        controller.clearToast()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = currentScreen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen_transition"
        ) { screen ->
            when (screen) {
                AppScreen.MAIN_MENU -> MainMenuScreen(
                    userProfile = userProfile,
                    onEditDeviceOrPromo = controller::submitDeviceNameOrPromo,
                    onPlayClick = { controller.navigateTo(AppScreen.PLAY_MODE_SELECT) },
                    onShopClick = { controller.navigateTo(AppScreen.SHOP) },
                    onSettingsClick = { controller.navigateTo(AppScreen.SETTINGS) }
                )

                AppScreen.PLAY_MODE_SELECT -> PlayModeSelectScreen(
                    onBack = { controller.navigateTo(AppScreen.MAIN_MENU) },
                    onPlayWithBot = controller::startBotMatch,
                    onPlayWithWifi = { controller.navigateTo(AppScreen.WIFI_ROLE_SELECT) }
                )

                AppScreen.WIFI_ROLE_SELECT -> WifiRoleSelectScreen(
                    onBack = { controller.navigateTo(AppScreen.PLAY_MODE_SELECT) },
                    onSelectHost = controller::openWifiHostLobby,
                    onSelectWifiClient = controller::openWifiClientLobby
                )

                AppScreen.WIFI_HOST_LOBBY -> WifiHostLobbyScreen(
                    lobbyState = lobbyState,
                    onBack = controller::leaveLobbyOrGame,
                    onRefreshIp = controller::refreshHostNetwork,
                    onStartMatch = controller::startWifiHostMatch
                )

                AppScreen.WIFI_CLIENT_LOBBY -> WifiClientLobbyScreen(
                    lobbyState = lobbyState,
                    onBack = controller::leaveLobbyOrGame,
                    onConnect = controller::connectToWifiHost
                )

                AppScreen.SHOP -> ShopScreen(
                    userProfile = userProfile,
                    onBack = { controller.navigateTo(AppScreen.MAIN_MENU) },
                    onBuyOrEquipCue = controller::buyOrEquipCue,
                    onBuyOrEquipBallTheme = controller::buyOrEquipBallTheme,
                    onBuyOrEquipTable = controller::buyOrEquipTableTheme
                )

                AppScreen.SETTINGS -> SettingsScreen(
                    userProfile = userProfile,
                    onBack = { controller.navigateTo(AppScreen.MAIN_MENU) },
                    onToggleSound = controller::setSoundEnabled,
                    onToggleVibration = controller::setVibrationEnabled,
                    onSelectBotDifficulty = controller::setBotDifficulty,
                    onSelectAimAssist = controller::setAimAssistLevel
                )

                AppScreen.GAME_3D -> Game3DScreen(
                    gameUi = gameUi,
                    userProfile = userProfile,
                    balls = controller.physics.balls,
                    renderVersion = controller.renderVersion,
                    aimAngleRad = controller.aimAngleRad,
                    cuePullback = controller.cuePullback,
                    aimGuide = controller.aimGuide,
                    onAimDelta = controller::onAimDelta,
                    onPowerDrag = controller::onPowerDrag,
                    onPowerRelease = controller::onPowerRelease,
                    onPlaceCueBall = controller::onPlaceCueBall,
                    onConfirmCueBall = controller::confirmCueBallPlacement,
                    onToggleCamera = controller::toggleCameraMode,
                    onSetSpin = controller::setCueSpin,
                    onReplayBot = controller::startBotMatch,
                    onExitToMenu = controller::leaveLobbyOrGame
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = CardSurfaceElevated,
                contentColor = IvoryText,
                actionColor = EmeraldPrimary
            )
        }
    }
}
