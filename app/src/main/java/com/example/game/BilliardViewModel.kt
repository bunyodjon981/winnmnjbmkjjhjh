package com.example.game

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.BilliardSoundEngine
import com.example.data.AimAssistLevel
import com.example.data.BallThemeItem
import com.example.data.BotDifficulty
import com.example.data.CueStickItem
import com.example.data.ShopCatalog
import com.example.data.TableThemeItem
import com.example.data.UserPrefsRepository
import com.example.data.UserProfileState
import com.example.network.LanMessage
import com.example.network.LobbyNetworkState
import com.example.network.WifiLanManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2

enum class AppScreen {
    MAIN_MENU,
    PLAY_MODE_SELECT,
    WIFI_ROLE_SELECT,
    WIFI_HOST_LOBBY,
    WIFI_CLIENT_LOBBY,
    SHOP,
    SETTINGS,
    GAME_3D
}

data class GameUiState(
    val mode: GameMode = GameMode.BOT,
    val phase: GamePhase = GamePhase.AIMING,
    val players: List<PlayerInfo> = emptyList(),
    val currentTurnIndex: Int = 0,
    val localPlayerId: Int = 0,
    val bannerMessage: String = "",
    val winnerName: String? = null,
    val winnerReason: String = "",
    val rewardEarned: Int = 0,
    val topDownCamera: Boolean = false,
    val spinX: Float = 0f,
    val spinY: Float = 0f,
    val pocketedBallIds: List<Int> = emptyList()
)

class BilliardViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = UserPrefsRepository(application)
    val soundEngine = BilliardSoundEngine(application)
    val lanManager = WifiLanManager(application)
    val physics = BilliardPhysicsEngine()

    val userProfile: StateFlow<UserProfileState> = prefsRepo.userState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserProfileState())

    val lobbyState: StateFlow<LobbyNetworkState> = lanManager.lobbyState

    private val _currentScreen = MutableStateFlow(AppScreen.MAIN_MENU)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _gameUi = MutableStateFlow(GameUiState())
    val gameUi: StateFlow<GameUiState> = _gameUi.asStateFlow()

    var aimAngleRad by mutableFloatStateOf(0f)
        private set
    var cuePullback by mutableFloatStateOf(0f)
        private set
    var aimGuide by mutableStateOf<AimGuideResult?>(null)
        private set

    private var pendingShotPower = 0f
    private var pendingShotAngle = 0f
    private var pendingSpinX = 0f
    private var pendingSpinY = 0f
    private var lastStateBroadcastMs = 0L
    private var lastAimBroadcastMs = 0L
    private var botTurnJob: Job? = null
    private var simulationJob: Job? = null
    private var isBreakShot = true

    private val physicsListener = object : PhysicsEventListener {
        override fun onBallCollision(intensity: Float) {
            soundEngine.playBallHit(intensity)
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                lanManager.hostBroadcastSound("ball", intensity)
            }
        }

        override fun onCushionHit(intensity: Float) {
            soundEngine.playCushion(intensity)
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                lanManager.hostBroadcastSound("cushion", intensity)
            }
        }

        override fun onBallPocketed(ballId: Int) {
            soundEngine.playPocket()
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                lanManager.hostBroadcastSound("pocket", 1f)
            }
        }
    }

    init {
        viewModelScope.launch {
            userProfile.collect { profile ->
                soundEngine.soundEnabled = profile.soundEnabled
                soundEngine.vibrationEnabled = profile.vibrationEnabled
            }
        }

        viewModelScope.launch {
            lanManager.messages.collect { msg ->
                handleLanMessage(msg)
            }
        }
    }

    fun navigateTo(screen: AppScreen) {
        _currentScreen.value = screen
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun submitDeviceNameOrPromo(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val lower = trimmed.lowercase()
        if (lower.startsWith("balans_")) {
            val amountStr = lower.removePrefix("balans_").trim()
            val amount = amountStr.toIntOrNull()
            if (amount != null && amount > 0) {
                viewModelScope.launch {
                    prefsRepo.addCoins(amount)
                    soundEngine.playWin()
                    _toastMessage.value = "+$amount tanga hisobingizga qoʻshildi!"
                }
                return
            }
        }

        viewModelScope.launch {
            prefsRepo.setDeviceName(trimmed)
            _toastMessage.value = "Qurilma nomi saqlandi: $trimmed"
        }
    }

    fun buyOrEquipCue(item: CueStickItem) {
        viewModelScope.launch {
            val alreadyOwned = item.id in userProfile.value.unlockedCues
            val ok = prefsRepo.buyOrEquipCue(item)
            if (ok) {
                soundEngine.playPocket()
                _toastMessage.value = if (alreadyOwned) "${item.nameUz} tanlandi" else "${item.nameUz} sotib olindi!"
            } else {
                soundEngine.playFoul()
                _toastMessage.value = "Tanga yetarli emas (${item.price} kerak)"
            }
        }
    }

    fun buyOrEquipBallTheme(item: BallThemeItem) {
        viewModelScope.launch {
            val alreadyOwned = item.id in userProfile.value.unlockedBallThemes
            val ok = prefsRepo.buyOrEquipBallTheme(item)
            if (ok) {
                soundEngine.playPocket()
                _toastMessage.value = if (alreadyOwned) "${item.nameUz} tanlandi" else "${item.nameUz} sotib olindi!"
            } else {
                soundEngine.playFoul()
                _toastMessage.value = "Tanga yetarli emas (${item.price} kerak)"
            }
        }
    }

    fun buyOrEquipTableTheme(item: TableThemeItem) {
        viewModelScope.launch {
            val alreadyOwned = item.id in userProfile.value.unlockedTables
            val ok = prefsRepo.buyOrEquipTableTheme(item)
            if (ok) {
                soundEngine.playPocket()
                _toastMessage.value = if (alreadyOwned) "${item.nameUz} tanlandi" else "${item.nameUz} sotib olindi!"
            } else {
                soundEngine.playFoul()
                _toastMessage.value = "Tanga yetarli emas (${item.price} kerak)"
            }
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSoundEnabled(enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVibrationEnabled(enabled) }
    }

    fun setBotDifficulty(diff: BotDifficulty) {
        viewModelScope.launch { prefsRepo.setBotDifficulty(diff) }
    }

    fun setAimAssistLevel(level: AimAssistLevel) {
        viewModelScope.launch { prefsRepo.setAimAssistLevel(level) }
    }

    fun startBotMatch() {
        botTurnJob?.cancel()
        simulationJob?.cancel()
        lanManager.stopAll()
        physics.resetRack()
        isBreakShot = true
        aimAngleRad = 0f
        cuePullback = 0f

        val myName = userProfile.value.deviceName
        val players = listOf(
            PlayerInfo(id = 0, name = myName, isBot = false, isHost = true),
            PlayerInfo(id = 1, name = "Bot (${userProfile.value.botDifficulty.labelUz})", isBot = true)
        )

        _gameUi.value = GameUiState(
            mode = GameMode.BOT,
            phase = GamePhase.AIMING,
            players = players,
            currentTurnIndex = 0,
            localPlayerId = 0,
            bannerMessage = "$myName navbati — Boshlangʻich zarba!"
        )
        refreshAimGuide()
        _currentScreen.value = AppScreen.GAME_3D
    }

    fun openWifiHostLobby() {
        lanManager.startHostServer(userProfile.value.deviceName)
        _currentScreen.value = AppScreen.WIFI_HOST_LOBBY
    }

    fun refreshHostNetwork() {
        lanManager.startHostServer(userProfile.value.deviceName)
    }

    fun startWifiHostMatch() {
        val players = lobbyState.value.players
        if (players.size < 2) {
            _toastMessage.value = "Kamida 2 ta oʻyinchi boʻlishi kerak!"
            return
        }
        botTurnJob?.cancel()
        simulationJob?.cancel()
        physics.resetRack()
        isBreakShot = true
        aimAngleRad = 0f
        cuePullback = 0f

        val initialPlayers = players.map { it.copy(score = 0, group = BallGroup.NONE, pocketedCount = 0) }
        val encoded = physics.encodeState()
        lanManager.hostBroadcastStart(initialPlayers, encoded)

        _gameUi.value = GameUiState(
            mode = GameMode.WIFI_HOST,
            phase = GamePhase.AIMING,
            players = initialPlayers,
            currentTurnIndex = 0,
            localPlayerId = 0,
            bannerMessage = "${initialPlayers.first().name} navbati!"
        )
        refreshAimGuide()
        _currentScreen.value = AppScreen.GAME_3D
    }

    fun openWifiClientLobby() {
        lanManager.stopAll()
        _currentScreen.value = AppScreen.WIFI_CLIENT_LOBBY
    }

    fun connectToWifiHost(ip: String) {
        lanManager.connectToHost(ip, userProfile.value.deviceName)
    }

    fun leaveLobbyOrGame() {
        botTurnJob?.cancel()
        simulationJob?.cancel()
        lanManager.stopAll()
        _currentScreen.value = AppScreen.MAIN_MENU
    }

    fun isLocalPlayersTurn(): Boolean {
        val ui = _gameUi.value
        val active = ui.players.getOrNull(ui.currentTurnIndex) ?: return false
        return active.id == ui.localPlayerId && !active.isBot
    }

    fun toggleCameraMode() {
        _gameUi.value = _gameUi.value.copy(topDownCamera = !_gameUi.value.topDownCamera)
    }

    fun setCueSpin(sx: Float, sy: Float) {
        if (!isLocalPlayersTurn()) return
        _gameUi.value = _gameUi.value.copy(
            spinX = sx.coerceIn(-1f, 1f),
            spinY = sy.coerceIn(-1f, 1f)
        )
    }

    fun onAimDelta(deltaRad: Float) {
        if (!isLocalPlayersTurn() || _gameUi.value.phase != GamePhase.AIMING) return
        aimAngleRad += deltaRad
        refreshAimGuide()
        maybeSendClientAim()
    }

    fun onPowerDrag(pullbackNormalized: Float) {
        if (!isLocalPlayersTurn() || _gameUi.value.phase != GamePhase.AIMING) return
        cuePullback = pullbackNormalized.coerceIn(0f, 1f)
        maybeSendClientAim()
    }

    fun onPowerRelease() {
        if (!isLocalPlayersTurn() || _gameUi.value.phase != GamePhase.AIMING) return
        val power = cuePullback
        if (power < 0.06f) {
            cuePullback = 0f
            maybeSendClientAim()
            return
        }
        val ui = _gameUi.value
        if (ui.mode == GameMode.WIFI_CLIENT) {
            lanManager.clientSendShoot(aimAngleRad, power, ui.spinX, ui.spinY)
            cuePullback = 0f
            _gameUi.value = ui.copy(phase = GamePhase.SIMULATING)
        } else {
            triggerShotAnimation(aimAngleRad, power, ui.spinX, ui.spinY)
        }
    }

    fun onPlaceCueBall(x: Float, z: Float) {
        if (!isLocalPlayersTurn() || _gameUi.value.phase != GamePhase.BALL_IN_HAND) return
        if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
            lanManager.clientSendPlaceCueBall(x, z)
        } else if (physics.isPositionFreeForCueBall(x, z)) {
            val cue = physics.balls[0]
            cue.pocketed = false
            cue.pocketAnim = 0f
            cue.y = BilliardConstants.BALL_RADIUS
            cue.x = x
            cue.z = z
            refreshAimGuide()
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                lanManager.hostBroadcastState(physics.encodeState())
            }
        }
    }

    fun confirmCueBallPlacement() {
        if (!isLocalPlayersTurn() || _gameUi.value.phase != GamePhase.BALL_IN_HAND) return
        if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
            val cue = physics.balls[0]
            lanManager.clientSendPlaceCueBall(cue.x, cue.z)
            _gameUi.value = _gameUi.value.copy(phase = GamePhase.AIMING)
            refreshAimGuide()
        } else {
            _gameUi.value = _gameUi.value.copy(phase = GamePhase.AIMING)
            refreshAimGuide()
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                val ui = _gameUi.value
                lanManager.hostBroadcastMeta(ui.currentTurnIndex, GamePhase.AIMING.name, ui.bannerMessage, ui.players)
            }
        }
    }

    /**
     * Runs cue strike animation and 60Hz ball simulation safely on MainScope coroutine
     * so GLThread never mutates Compose snapshot state.
     */
    private fun triggerShotAnimation(angleRad: Float, power: Float, spinX: Float, spinY: Float) {
        pendingShotAngle = angleRad
        pendingShotPower = power
        pendingSpinX = spinX
        pendingSpinY = spinY
        cuePullback = power
        _gameUi.value = _gameUi.value.copy(phase = GamePhase.SHOOTING_ANIM)

        simulationJob?.cancel()
        simulationJob = viewModelScope.launch(Dispatchers.Main) {
            // 1. Animate crisp cue forward strike (~65ms)
            while (isActive && cuePullback > 0.01f) {
                cuePullback = (cuePullback - 0.26f).coerceAtLeast(0f)
                delay(14L)
            }
            cuePullback = 0f

            val cueMult = ShopCatalog.cueById(userProfile.value.equippedCueId).powerMultiplier
            physics.executeShot(pendingShotAngle, pendingShotPower, cueMult, pendingSpinX, pendingSpinY)
            soundEngine.playCueStrike(pendingShotPower)
            if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                lanManager.hostBroadcastSound("cue", pendingShotPower)
            }
            _gameUi.value = _gameUi.value.copy(phase = GamePhase.SIMULATING)

            // 2. Step physics at 60Hz
            var lastNs = System.nanoTime()
            while (isActive && _currentScreen.value == AppScreen.GAME_3D) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.032f)
                lastNs = nowNs

                val stillMoving = physics.step(dt, physicsListener)
                val nowMs = System.currentTimeMillis()
                if (_gameUi.value.mode == GameMode.WIFI_HOST && nowMs - lastStateBroadcastMs >= 32L) {
                    lastStateBroadcastMs = nowMs
                    lanManager.hostBroadcastState(physics.encodeState())
                }
                if (!stillMoving) {
                    if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                        lanManager.hostBroadcastState(physics.encodeState())
                    }
                    evaluateTurnAfterShot()
                    break
                }
                delay(16L)
            }
        }
    }

    fun onGlFrameTick(@Suppress("UNUSED_PARAMETER") dt: Float) {
        // Physics & state transitions are driven safely on Main coroutine; GLThread renders at full speed.
    }

    private fun evaluateTurnAfterShot() {
        val ui = _gameUi.value
        val players = ui.players.toMutableList()
        if (players.isEmpty()) return

        val currIdx = ui.currentTurnIndex.coerceIn(0, players.lastIndex)
        val currPlayer = players[currIdx]
        val scratched = physics.didCueBallScratch()
        val firstHit = physics.getFirstHitBallId()
        val pocketed = physics.getShotPocketedIds()
        val isTwoPlayer8Ball = players.size == 2

        val pocketedSummary = physics.balls.filter { it.id != 0 && it.pocketed }.map { it.id }

        if (isTwoPlayer8Ball) {
            val oppIdx = (currIdx + 1) % 2
            val oppPlayer = players[oppIdx]

            if (8 in pocketed) {
                val remainingOwn = when (currPlayer.group) {
                    BallGroup.SOLIDS -> physics.balls.any { it.id in 1..7 && !it.pocketed }
                    BallGroup.STRIPES -> physics.balls.any { it.id in 9..15 && !it.pocketed }
                    BallGroup.NONE -> true
                }
                if (scratched || remainingOwn || isBreakShot) {
                    finishMatch(
                        winner = oppPlayer,
                        reason = "${currPlayer.name} 8-toʻpni qoidabuzarlik bilan kiritdi!",
                        players = players,
                        pocketedAll = pocketedSummary
                    )
                } else {
                    finishMatch(
                        winner = currPlayer,
                        reason = "${currPlayer.name} 8-toʻpni chiroyli tarzda kiritib gʻalaba qozondi!",
                        players = players,
                        pocketedAll = pocketedSummary
                    )
                }
                isBreakShot = false
                return
            }

            var keepTurn = false
            var foul = scratched || (firstHit == null)

            if (!foul && currPlayer.group != BallGroup.NONE && firstHit != null) {
                val ownGroupCleared = when (currPlayer.group) {
                    BallGroup.SOLIDS -> physics.balls.none { it.id in 1..7 && !it.pocketed }
                    BallGroup.STRIPES -> physics.balls.none { it.id in 9..15 && !it.pocketed }
                    BallGroup.NONE -> false
                }
                val hitValid = when {
                    ownGroupCleared -> firstHit == 8
                    currPlayer.group == BallGroup.SOLIDS -> firstHit in 1..7
                    currPlayer.group == BallGroup.STRIPES -> firstHit in 9..15
                    else -> true
                }
                if (!hitValid) foul = true
            }

            if (!foul && currPlayer.group == BallGroup.NONE && !isBreakShot) {
                val firstPocketed = pocketed.firstOrNull { it != 8 }
                if (firstPocketed != null) {
                    val claimed = if (firstPocketed in 1..7) BallGroup.SOLIDS else BallGroup.STRIPES
                    val oppClaimed = if (claimed == BallGroup.SOLIDS) BallGroup.STRIPES else BallGroup.SOLIDS
                    players[currIdx] = currPlayer.copy(group = claimed)
                    players[oppIdx] = oppPlayer.copy(group = oppClaimed)
                }
            }

            val updatedCurr = players[currIdx]
            if (!foul && pocketed.isNotEmpty()) {
                val scoredOwn = when (updatedCurr.group) {
                    BallGroup.NONE -> pocketed.any { it != 8 }
                    BallGroup.SOLIDS -> pocketed.any { it in 1..7 }
                    BallGroup.STRIPES -> pocketed.any { it in 9..15 }
                }
                if (scoredOwn) keepTurn = true
            }
            players[currIdx] = updatedCurr.copy(
                pocketedCount = updatedCurr.pocketedCount + pocketed.size,
                score = updatedCurr.score + pocketed.size * 10
            )

            isBreakShot = false
            if (scratched) {
                physics.respawnCueBallSafe()
            }

            val nextIdx = if (!foul && keepTurn) currIdx else oppIdx
            val nextPhase = if (foul) GamePhase.BALL_IN_HAND else GamePhase.AIMING
            val nextPlayer = players[nextIdx]
            val banner = when {
                foul -> {
                    soundEngine.playFoul()
                    if (ui.mode == GameMode.WIFI_HOST) lanManager.hostBroadcastSound("foul", 1f)
                    "Qoidabuzarlik! ${nextPlayer.name} oq toʻpni xohlagan joyga qoʻyadi"
                }
                keepTurn -> "${nextPlayer.name} toʻp kiritdi — yana zarba!"
                else -> "${nextPlayer.name} navbati"
            }

            applyNextTurnState(players, nextIdx, nextPhase, banner, pocketedSummary)
        } else {
            val foul = scratched || (firstHit == null)
            var earnedPoints = 0
            for (bid in pocketed) {
                earnedPoints += if (bid == 8) 30 else 10
            }
            if (foul) earnedPoints -= 5

            players[currIdx] = currPlayer.copy(
                score = (currPlayer.score + earnedPoints).coerceAtLeast(0),
                pocketedCount = currPlayer.pocketedCount + pocketed.size
            )

            isBreakShot = false
            if (scratched) {
                physics.respawnCueBallSafe()
            }

            val allCleared = physics.balls.none { it.id != 0 && !it.pocketed }
            if (allCleared) {
                val topWinner = players.maxByOrNull { it.score } ?: players[currIdx]
                finishMatch(
                    winner = topWinner,
                    reason = "Barcha toʻplar kiritildi! Eng koʻp ball: ${topWinner.score}",
                    players = players,
                    pocketedAll = pocketedSummary
                )
                return
            }

            val keepTurn = !foul && pocketed.isNotEmpty()
            val nextIdx = if (keepTurn) currIdx else (currIdx + 1) % players.size
            val nextPhase = if (foul) GamePhase.BALL_IN_HAND else GamePhase.AIMING
            val nextPlayer = players[nextIdx]
            val banner = when {
                foul -> {
                    soundEngine.playFoul()
                    if (ui.mode == GameMode.WIFI_HOST) lanManager.hostBroadcastSound("foul", 1f)
                    "Qoidabuzarlik! ${nextPlayer.name} oq toʻpni joylashtiradi"
                }
                keepTurn -> "${nextPlayer.name} +$earnedPoints ball oldi — yana zarba!"
                else -> "${nextPlayer.name} navbati"
            }
            applyNextTurnState(players, nextIdx, nextPhase, banner, pocketedSummary)
        }
    }

    private fun applyNextTurnState(
        players: List<PlayerInfo>,
        nextIdx: Int,
        nextPhase: GamePhase,
        banner: String,
        pocketedSummary: List<Int>
    ) {
        val ui = _gameUi.value
        _gameUi.value = ui.copy(
            players = players,
            currentTurnIndex = nextIdx,
            phase = nextPhase,
            bannerMessage = banner,
            spinX = 0f,
            spinY = 0f,
            pocketedBallIds = pocketedSummary
        )
        pointCueTowardNearestTarget(players[nextIdx].group)
        refreshAimGuide()

        if (ui.mode == GameMode.WIFI_HOST) {
            lanManager.hostBroadcastState(physics.encodeState())
            lanManager.hostBroadcastMeta(nextIdx, nextPhase.name, banner, players)
        } else if (ui.mode == GameMode.BOT && players[nextIdx].isBot) {
            scheduleBotTurn()
        }
    }

    private fun finishMatch(
        winner: PlayerInfo,
        reason: String,
        players: List<PlayerInfo>,
        pocketedAll: List<Int>
    ) {
        val ui = _gameUi.value
        val didLocalWin = winner.id == ui.localPlayerId
        val reward = if (didLocalWin) {
            if (ui.mode == GameMode.BOT) 150 else 300
        } else 0

        if (didLocalWin) {
            soundEngine.playWin()
        } else {
            soundEngine.playFoul()
        }

        viewModelScope.launch {
            prefsRepo.recordMatchResult(won = didLocalWin, rewardCoins = reward)
        }

        _gameUi.value = ui.copy(
            phase = GamePhase.GAME_OVER,
            players = players,
            winnerName = winner.name,
            winnerReason = reason,
            rewardEarned = reward,
            pocketedBallIds = pocketedAll,
            bannerMessage = "${winner.name} gʻalaba qozondi!"
        )

        if (ui.mode == GameMode.WIFI_HOST) {
            lanManager.hostBroadcastMeta(ui.currentTurnIndex, GamePhase.GAME_OVER.name, "${winner.name} gʻalaba qozondi!", players)
            lanManager.hostBroadcastGameOver(winner.id, winner.name, reason)
        }
    }

    private fun scheduleBotTurn() {
        botTurnJob?.cancel()
        botTurnJob = viewModelScope.launch {
            delay(750L)
            val ui = _gameUi.value
            if (ui.phase == GamePhase.BALL_IN_HAND) {
                physics.respawnCueBallSafe()
                _gameUi.value = _gameUi.value.copy(phase = GamePhase.AIMING)
                delay(450L)
            }
            val bot = _gameUi.value.players.getOrNull(_gameUi.value.currentTurnIndex) ?: return@launch
            if (!bot.isBot) return@launch

            val (targetAngle, power) = physics.chooseBotShot(bot.group, userProfile.value.botDifficulty)
            val startAngle = aimAngleRad
            val steps = 16
            var diff = targetAngle - startAngle
            while (diff > PI) diff -= (2f * PI.toFloat())
            while (diff < -PI) diff += (2f * PI.toFloat())

            for (i in 1..steps) {
                aimAngleRad = startAngle + diff * (i.toFloat() / steps)
                refreshAimGuide()
                delay(24L)
            }
            for (p in 1..8) {
                cuePullback = power * (p / 8f)
                delay(28L)
            }
            delay(180L)
            triggerShotAnimation(aimAngleRad, power, 0f, 0f)
        }
    }

    private fun pointCueTowardNearestTarget(group: BallGroup) {
        val cue = physics.balls[0]
        if (cue.pocketed) return
        val targets = physics.balls.filter { b ->
            !b.pocketed && b.id != 0 && when (group) {
                BallGroup.NONE -> b.id != 8
                BallGroup.SOLIDS -> b.id in 1..7
                BallGroup.STRIPES -> b.id in 9..15
            }
        }.ifEmpty { physics.balls.filter { !it.pocketed && it.id != 0 } }
        val closest = targets.minByOrNull {
            val dx = it.x - cue.x
            val dz = it.z - cue.z
            dx * dx + dz * dz
        } ?: return
        aimAngleRad = atan2(closest.z - cue.z, closest.x - cue.x)
    }

    private fun refreshAimGuide() {
        val profile = userProfile.value
        val cueBonus = ShopCatalog.cueById(profile.equippedCueId).aimLengthBonus
        val factor = profile.aimAssistLevel.lengthFactor + cueBonus
        aimGuide = physics.computeAimGuide(aimAngleRad, factor)
    }

    private fun maybeSendClientAim() {
        val ui = _gameUi.value
        val now = System.currentTimeMillis()
        if (ui.mode == GameMode.WIFI_CLIENT && now - lastAimBroadcastMs >= 45L) {
            lastAimBroadcastMs = now
            lanManager.clientSendAim(aimAngleRad, cuePullback)
        } else if (ui.mode == GameMode.WIFI_HOST && now - lastAimBroadcastMs >= 45L) {
            lastAimBroadcastMs = now
            lanManager.hostBroadcastAim(aimAngleRad, cuePullback)
        }
    }

    private fun handleLanMessage(msg: LanMessage) {
        when (msg) {
            is LanMessage.GameStarted -> {
                physics.applyEncodedState(msg.ballsData)
                val myId = lanManager.lobbyState.value.localPlayerId
                _gameUi.value = GameUiState(
                    mode = GameMode.WIFI_CLIENT,
                    phase = GamePhase.AIMING,
                    players = msg.players,
                    currentTurnIndex = 0,
                    localPlayerId = myId,
                    bannerMessage = "${msg.players.firstOrNull()?.name.orEmpty()} navbati!"
                )
                refreshAimGuide()
                _currentScreen.value = AppScreen.GAME_3D
            }
            is LanMessage.StateFrame -> {
                if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
                    physics.applyEncodedState(msg.ballsData)
                }
            }
            is LanMessage.AimSync -> {
                if (_gameUi.value.mode == GameMode.WIFI_CLIENT && !isLocalPlayersTurn()) {
                    aimAngleRad = msg.angleRad
                    cuePullback = msg.pullback
                    refreshAimGuide()
                }
            }
            is LanMessage.MetaSync -> {
                if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
                    val phase = runCatching { GamePhase.valueOf(msg.phaseName) }.getOrDefault(GamePhase.AIMING)
                    val pocketedAll = physics.balls.filter { it.id != 0 && it.pocketed }.map { it.id }
                    _gameUi.value = _gameUi.value.copy(
                        currentTurnIndex = msg.currentTurnIndex,
                        phase = phase,
                        bannerMessage = msg.bannerText,
                        players = msg.players,
                        pocketedBallIds = pocketedAll
                    )
                    if (isLocalPlayersTurn() && (phase == GamePhase.AIMING || phase == GamePhase.BALL_IN_HAND)) {
                        pointCueTowardNearestTarget(msg.players.getOrNull(msg.currentTurnIndex)?.group ?: BallGroup.NONE)
                    }
                    refreshAimGuide()
                }
            }
            is LanMessage.SoundEvent -> {
                if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
                    when (msg.type) {
                        "ball" -> soundEngine.playBallHit(msg.intensity)
                        "cue" -> soundEngine.playCueStrike(msg.intensity)
                        "cushion" -> soundEngine.playCushion(msg.intensity)
                        "pocket" -> soundEngine.playPocket()
                        "foul" -> soundEngine.playFoul()
                    }
                }
            }
            is LanMessage.GameOver -> {
                if (_gameUi.value.mode == GameMode.WIFI_CLIENT) {
                    val won = msg.winnerId == _gameUi.value.localPlayerId
                    val reward = if (won) 300 else 0
                    if (won) soundEngine.playWin() else soundEngine.playFoul()
                    viewModelScope.launch {
                        prefsRepo.recordMatchResult(won = won, rewardCoins = reward)
                    }
                    _gameUi.value = _gameUi.value.copy(
                        phase = GamePhase.GAME_OVER,
                        winnerName = msg.winnerName,
                        winnerReason = msg.reason,
                        rewardEarned = reward
                    )
                }
            }
            is LanMessage.ClientAim -> {
                if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                    val active = _gameUi.value.players.getOrNull(_gameUi.value.currentTurnIndex)
                    if (active?.id == msg.playerId) {
                        aimAngleRad = msg.angleRad
                        cuePullback = msg.pullback
                        refreshAimGuide()
                        lanManager.hostBroadcastAim(msg.angleRad, msg.pullback)
                    }
                }
            }
            is LanMessage.ClientShoot -> {
                if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                    val active = _gameUi.value.players.getOrNull(_gameUi.value.currentTurnIndex)
                    if (active?.id == msg.playerId && _gameUi.value.phase == GamePhase.AIMING) {
                        aimAngleRad = msg.angleRad
                        triggerShotAnimation(msg.angleRad, msg.power, msg.spinX, msg.spinY)
                    }
                }
            }
            is LanMessage.ClientPlaceCueBall -> {
                if (_gameUi.value.mode == GameMode.WIFI_HOST) {
                    val active = _gameUi.value.players.getOrNull(_gameUi.value.currentTurnIndex)
                    if (active?.id == msg.playerId && _gameUi.value.phase == GamePhase.BALL_IN_HAND) {
                        if (physics.isPositionFreeForCueBall(msg.x, msg.z)) {
                            val cue = physics.balls[0]
                            cue.pocketed = false
                            cue.pocketAnim = 0f
                            cue.y = BilliardConstants.BALL_RADIUS
                            cue.x = msg.x
                            cue.z = msg.z
                            lanManager.hostBroadcastState(physics.encodeState())
                        }
                    }
                }
            }
            is LanMessage.Disconnected -> {
                if (_currentScreen.value == AppScreen.WIFI_CLIENT_LOBBY || _currentScreen.value == AppScreen.GAME_3D) {
                    _toastMessage.value = msg.reason
                    if (_currentScreen.value == AppScreen.GAME_3D) {
                        _currentScreen.value = AppScreen.MAIN_MENU
                    }
                }
            }
            is LanMessage.LobbyUpdated -> Unit
        }
    }

    override fun onCleared() {
        super.onCleared()
        simulationJob?.cancel()
        botTurnJob?.cancel()
        lanManager.stopAll()
        soundEngine.release()
    }
}
