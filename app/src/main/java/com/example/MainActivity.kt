package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.game.AppScreen
import com.example.game.BilliardViewModel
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            BilliardTheme {
                BilliardAppRoot()
            }
        }
    }
}

@Composable
fun BilliardAppRoot(vm: BilliardViewModel = viewModel()) {
    val currentScreen by vm.currentScreen.collectAsStateWithLifecycle()
    val userProfile by vm.userProfile.collectAsStateWithLifecycle()
    val lobbyState by vm.lobbyState.collectAsStateWithLifecycle()
    val gameUi by vm.gameUi.collectAsStateWithLifecycle()
    val toastMessage by vm.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearToast()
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
                    onEditDeviceOrPromo = vm::submitDeviceNameOrPromo,
                    onPlayClick = { vm.navigateTo(AppScreen.PLAY_MODE_SELECT) },
                    onShopClick = { vm.navigateTo(AppScreen.SHOP) },
                    onSettingsClick = { vm.navigateTo(AppScreen.SETTINGS) }
                )

                AppScreen.PLAY_MODE_SELECT -> PlayModeSelectScreen(
                    onBack = { vm.navigateTo(AppScreen.MAIN_MENU) },
                    onPlayWithBot = vm::startBotMatch,
                    onPlayWithWifi = { vm.navigateTo(AppScreen.WIFI_ROLE_SELECT) }
                )

                AppScreen.WIFI_ROLE_SELECT -> WifiRoleSelectScreen(
                    onBack = { vm.navigateTo(AppScreen.PLAY_MODE_SELECT) },
                    onSelectHost = vm::openWifiHostLobby,
                    onSelectWifiClient = vm::openWifiClientLobby
                )

                AppScreen.WIFI_HOST_LOBBY -> WifiHostLobbyScreen(
                    lobbyState = lobbyState,
                    onBack = vm::leaveLobbyOrGame,
                    onRefreshIp = vm::refreshHostNetwork,
                    onStartMatch = vm::startWifiHostMatch
                )

                AppScreen.WIFI_CLIENT_LOBBY -> WifiClientLobbyScreen(
                    lobbyState = lobbyState,
                    onBack = vm::leaveLobbyOrGame,
                    onConnect = vm::connectToWifiHost
                )

                AppScreen.SHOP -> ShopScreen(
                    userProfile = userProfile,
                    onBack = { vm.navigateTo(AppScreen.MAIN_MENU) },
                    onBuyOrEquipCue = vm::buyOrEquipCue,
                    onBuyOrEquipBallTheme = vm::buyOrEquipBallTheme,
                    onBuyOrEquipTable = vm::buyOrEquipTableTheme
                )

                AppScreen.SETTINGS -> SettingsScreen(
                    userProfile = userProfile,
                    onBack = { vm.navigateTo(AppScreen.MAIN_MENU) },
                    onToggleSound = vm::setSoundEnabled,
                    onToggleVibration = vm::setVibrationEnabled,
                    onSelectBotDifficulty = vm::setBotDifficulty,
                    onSelectAimAssist = vm::setAimAssistLevel
                )

                AppScreen.GAME_3D -> Game3DScreen(
                    gameUi = gameUi,
                    userProfile = userProfile,
                    balls = vm.physics.balls,
                    aimAngleRad = vm.aimAngleRad,
                    cuePullback = vm.cuePullback,
                    aimGuide = vm.aimGuide,
                    onFrameTick = vm::onGlFrameTick,
                    onAimDelta = vm::onAimDelta,
                    onPowerDrag = vm::onPowerDrag,
                    onPowerRelease = vm::onPowerRelease,
                    onPlaceCueBall = vm::onPlaceCueBall,
                    onConfirmCueBall = vm::confirmCueBallPlacement,
                    onToggleCamera = vm::toggleCameraMode,
                    onSetSpin = vm::setCueSpin,
                    onReplayBot = vm::startBotMatch,
                    onExitToMenu = vm::leaveLobbyOrGame
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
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
