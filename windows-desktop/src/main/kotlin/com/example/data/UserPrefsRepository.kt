package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.util.Properties

data class UserProfileState(
    val deviceName: String = defaultDeviceName(),
    val coins: Int = 250,
    val unlockedCues: Set<String> = setOf("maple_classic"),
    val unlockedBallThemes: Set<String> = setOf("classic"),
    val unlockedTables: Set<String> = setOf("tournament_green"),
    val equippedCueId: String = "maple_classic",
    val equippedBallThemeId: String = "classic",
    val equippedTableId: String = "tournament_green",
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val botDifficulty: BotDifficulty = BotDifficulty.ORTA,
    val aimAssistLevel: AimAssistLevel = AimAssistLevel.ORTA,
    val winsCount: Int = 0,
    val gamesPlayed: Int = 0
)

fun defaultDeviceName(): String {
    val host = runCatching { InetAddress.getLocalHost().hostName?.trim().orEmpty() }.getOrDefault("")
    val user = runCatching { System.getProperty("user.name")?.trim().orEmpty() }.getOrDefault("")
    val raw = when {
        host.isNotBlank() && !host.equals("localhost", ignoreCase = true) -> host
        user.isNotBlank() -> "$user PC"
        else -> "Windows PC"
    }
    return raw.take(18).ifBlank { "Windows PC" }
}

class UserPrefsRepository {

    private val prefsDir = File(System.getProperty("user.home"), ".billiard3d")
    private val prefsFile = File(prefsDir, "prefs.properties")
    private val lock = Any()

    private val _userState = MutableStateFlow(loadFromDisk())
    val userState: StateFlow<UserProfileState> = _userState.asStateFlow()

    private fun loadFromDisk(): UserProfileState = synchronized(lock) {
        val props = Properties()
        if (prefsFile.exists()) {
            runCatching {
                FileInputStream(prefsFile).use { props.load(it) }
            }
        }
        fun getSet(key: String, def: Set<String>): Set<String> {
            val raw = props.getProperty(key) ?: return def
            return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet().ifEmpty { def }
        }
        return UserProfileState(
            deviceName = props.getProperty("device_name")?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            coins = props.getProperty("coins")?.toIntOrNull() ?: 250,
            unlockedCues = getSet("unlocked_cues", setOf("maple_classic")),
            unlockedBallThemes = getSet("unlocked_balls", setOf("classic")),
            unlockedTables = getSet("unlocked_tables", setOf("tournament_green")),
            equippedCueId = props.getProperty("equipped_cue") ?: "maple_classic",
            equippedBallThemeId = props.getProperty("equipped_ball") ?: "classic",
            equippedTableId = props.getProperty("equipped_table") ?: "tournament_green",
            soundEnabled = props.getProperty("sound_enabled")?.toBooleanStrictOrNull() ?: true,
            vibrationEnabled = props.getProperty("vibration_enabled")?.toBooleanStrictOrNull() ?: true,
            botDifficulty = props.getProperty("bot_difficulty")?.let {
                runCatching { BotDifficulty.valueOf(it) }.getOrNull()
            } ?: BotDifficulty.ORTA,
            aimAssistLevel = props.getProperty("aim_assist")?.let {
                runCatching { AimAssistLevel.valueOf(it) }.getOrNull()
            } ?: AimAssistLevel.ORTA,
            winsCount = props.getProperty("wins_count")?.toIntOrNull() ?: 0,
            gamesPlayed = props.getProperty("games_played")?.toIntOrNull() ?: 0
        )
    }

    private fun saveToDisk(state: UserProfileState) {
        runCatching {
            if (!prefsDir.exists()) prefsDir.mkdirs()
            val props = Properties().apply {
                setProperty("device_name", state.deviceName)
                setProperty("coins", state.coins.toString())
                setProperty("unlocked_cues", state.unlockedCues.joinToString(","))
                setProperty("unlocked_balls", state.unlockedBallThemes.joinToString(","))
                setProperty("unlocked_tables", state.unlockedTables.joinToString(","))
                setProperty("equipped_cue", state.equippedCueId)
                setProperty("equipped_ball", state.equippedBallThemeId)
                setProperty("equipped_table", state.equippedTableId)
                setProperty("sound_enabled", state.soundEnabled.toString())
                setProperty("vibration_enabled", state.vibrationEnabled.toString())
                setProperty("bot_difficulty", state.botDifficulty.name)
                setProperty("aim_assist", state.aimAssistLevel.name)
                setProperty("wins_count", state.winsCount.toString())
                setProperty("games_played", state.gamesPlayed.toString())
            }
            FileOutputStream(prefsFile).use { props.store(it, "Billiard 3D Preferences") }
        }
    }

    private inline fun updateState(transform: (UserProfileState) -> UserProfileState) {
        synchronized(lock) {
            val updated = transform(_userState.value)
            _userState.value = updated
            saveToDisk(updated)
        }
    }

    fun setDeviceName(name: String) {
        val clean = name.trim().take(20).ifEmpty { defaultDeviceName() }
        updateState { it.copy(deviceName = clean) }
    }

    fun addCoins(amount: Int) {
        if (amount <= 0) return
        updateState { it.copy(coins = (it.coins + amount).coerceAtMost(999_999)) }
    }

    fun recordMatchResult(won: Boolean, rewardCoins: Int) {
        updateState { s ->
            s.copy(
                gamesPlayed = s.gamesPlayed + 1,
                winsCount = if (won) s.winsCount + 1 else s.winsCount,
                coins = if (won) (s.coins + rewardCoins).coerceAtMost(999_999) else s.coins
            )
        }
    }

    fun buyOrEquipCue(item: CueStickItem): Boolean = synchronized(lock) {
        val cur = _userState.value
        if (item.id in cur.unlockedCues) {
            val next = cur.copy(equippedCueId = item.id)
            _userState.value = next
            saveToDisk(next)
            return true
        }
        if (cur.coins >= item.price) {
            val next = cur.copy(
                coins = cur.coins - item.price,
                unlockedCues = cur.unlockedCues + item.id,
                equippedCueId = item.id
            )
            _userState.value = next
            saveToDisk(next)
            return true
        }
        return false
    }

    fun buyOrEquipBallTheme(item: BallThemeItem): Boolean = synchronized(lock) {
        val cur = _userState.value
        if (item.id in cur.unlockedBallThemes) {
            val next = cur.copy(equippedBallThemeId = item.id)
            _userState.value = next
            saveToDisk(next)
            return true
        }
        if (cur.coins >= item.price) {
            val next = cur.copy(
                coins = cur.coins - item.price,
                unlockedBallThemes = cur.unlockedBallThemes + item.id,
                equippedBallThemeId = item.id
            )
            _userState.value = next
            saveToDisk(next)
            return true
        }
        return false
    }

    fun buyOrEquipTableTheme(item: TableThemeItem): Boolean = synchronized(lock) {
        val cur = _userState.value
        if (item.id in cur.unlockedTables) {
            val next = cur.copy(equippedTableId = item.id)
            _userState.value = next
            saveToDisk(next)
            return true
        }
        if (cur.coins >= item.price) {
            val next = cur.copy(
                coins = cur.coins - item.price,
                unlockedTables = cur.unlockedTables + item.id,
                equippedTableId = item.id
            )
            _userState.value = next
            saveToDisk(next)
            return true
        }
        return false
    }

    fun setSoundEnabled(enabled: Boolean) {
        updateState { it.copy(soundEnabled = enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        updateState { it.copy(vibrationEnabled = enabled) }
    }

    fun setBotDifficulty(difficulty: BotDifficulty) {
        updateState { it.copy(botDifficulty = difficulty) }
    }

    fun setAimAssistLevel(level: AimAssistLevel) {
        updateState { it.copy(aimAssistLevel = level) }
    }
}
