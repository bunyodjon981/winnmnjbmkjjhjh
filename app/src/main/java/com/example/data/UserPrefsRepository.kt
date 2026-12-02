package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "billiard_prefs")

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
    val model = Build.MODEL?.trim().orEmpty()
    val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
    val raw = when {
        model.isEmpty() -> "Oʻyinchi"
        model.startsWith(manufacturer, ignoreCase = true) -> model
        manufacturer.isNotEmpty() -> "$manufacturer $model"
        else -> model
    }
    return raw.take(18).ifBlank { "Oʻyinchi" }
}

class UserPrefsRepository(private val context: Context) {

    private object Keys {
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val COINS = intPreferencesKey("coins")
        val UNLOCKED_CUES = stringSetPreferencesKey("unlocked_cues")
        val UNLOCKED_BALLS = stringSetPreferencesKey("unlocked_balls")
        val UNLOCKED_TABLES = stringSetPreferencesKey("unlocked_tables")
        val EQUIPPED_CUE = stringPreferencesKey("equipped_cue")
        val EQUIPPED_BALL = stringPreferencesKey("equipped_ball")
        val EQUIPPED_TABLE = stringPreferencesKey("equipped_table")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val BOT_DIFFICULTY = stringPreferencesKey("bot_difficulty")
        val AIM_ASSIST = stringPreferencesKey("aim_assist")
        val WINS_COUNT = intPreferencesKey("wins_count")
        val GAMES_PLAYED = intPreferencesKey("games_played")
    }

    val userState: Flow<UserProfileState> = context.dataStore.data.map { prefs ->
        UserProfileState(
            deviceName = prefs[Keys.DEVICE_NAME] ?: defaultDeviceName(),
            coins = prefs[Keys.COINS] ?: 250,
            unlockedCues = prefs[Keys.UNLOCKED_CUES] ?: setOf("maple_classic"),
            unlockedBallThemes = prefs[Keys.UNLOCKED_BALLS] ?: setOf("classic"),
            unlockedTables = prefs[Keys.UNLOCKED_TABLES] ?: setOf("tournament_green"),
            equippedCueId = prefs[Keys.EQUIPPED_CUE] ?: "maple_classic",
            equippedBallThemeId = prefs[Keys.EQUIPPED_BALL] ?: "classic",
            equippedTableId = prefs[Keys.EQUIPPED_TABLE] ?: "tournament_green",
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            botDifficulty = prefs[Keys.BOT_DIFFICULTY]?.let { runCatching { BotDifficulty.valueOf(it) }.getOrNull() }
                ?: BotDifficulty.ORTA,
            aimAssistLevel = prefs[Keys.AIM_ASSIST]?.let { runCatching { AimAssistLevel.valueOf(it) }.getOrNull() }
                ?: AimAssistLevel.ORTA,
            winsCount = prefs[Keys.WINS_COUNT] ?: 0,
            gamesPlayed = prefs[Keys.GAMES_PLAYED] ?: 0
        )
    }

    suspend fun setDeviceName(name: String) {
        val clean = name.trim().take(20).ifEmpty { defaultDeviceName() }
        context.dataStore.edit { it[Keys.DEVICE_NAME] = clean }
    }

    suspend fun addCoins(amount: Int) {
        if (amount <= 0) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.COINS] ?: 250
            prefs[Keys.COINS] = (current + amount).coerceAtMost(999_999)
        }
    }

    suspend fun recordMatchResult(won: Boolean, rewardCoins: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GAMES_PLAYED] = (prefs[Keys.GAMES_PLAYED] ?: 0) + 1
            if (won) {
                prefs[Keys.WINS_COUNT] = (prefs[Keys.WINS_COUNT] ?: 0) + 1
                prefs[Keys.COINS] = ((prefs[Keys.COINS] ?: 250) + rewardCoins).coerceAtMost(999_999)
            }
        }
    }

    suspend fun buyOrEquipCue(item: CueStickItem): Boolean {
        var success = false
        context.dataStore.edit { prefs ->
            val unlocked = prefs[Keys.UNLOCKED_CUES] ?: setOf("maple_classic")
            if (item.id in unlocked) {
                prefs[Keys.EQUIPPED_CUE] = item.id
                success = true
            } else {
                val coins = prefs[Keys.COINS] ?: 250
                if (coins >= item.price) {
                    prefs[Keys.COINS] = coins - item.price
                    prefs[Keys.UNLOCKED_CUES] = unlocked + item.id
                    prefs[Keys.EQUIPPED_CUE] = item.id
                    success = true
                }
            }
        }
        return success
    }

    suspend fun buyOrEquipBallTheme(item: BallThemeItem): Boolean {
        var success = false
        context.dataStore.edit { prefs ->
            val unlocked = prefs[Keys.UNLOCKED_BALLS] ?: setOf("classic")
            if (item.id in unlocked) {
                prefs[Keys.EQUIPPED_BALL] = item.id
                success = true
            } else {
                val coins = prefs[Keys.COINS] ?: 250
                if (coins >= item.price) {
                    prefs[Keys.COINS] = coins - item.price
                    prefs[Keys.UNLOCKED_BALLS] = unlocked + item.id
                    prefs[Keys.EQUIPPED_BALL] = item.id
                    success = true
                }
            }
        }
        return success
    }

    suspend fun buyOrEquipTableTheme(item: TableThemeItem): Boolean {
        var success = false
        context.dataStore.edit { prefs ->
            val unlocked = prefs[Keys.UNLOCKED_TABLES] ?: setOf("tournament_green")
            if (item.id in unlocked) {
                prefs[Keys.EQUIPPED_TABLE] = item.id
                success = true
            } else {
                val coins = prefs[Keys.COINS] ?: 250
                if (coins >= item.price) {
                    prefs[Keys.COINS] = coins - item.price
                    prefs[Keys.UNLOCKED_TABLES] = unlocked + item.id
                    prefs[Keys.EQUIPPED_TABLE] = item.id
                    success = true
                }
            }
        }
        return success
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setBotDifficulty(difficulty: BotDifficulty) {
        context.dataStore.edit { it[Keys.BOT_DIFFICULTY] = difficulty.name }
    }

    suspend fun setAimAssistLevel(level: AimAssistLevel) {
        context.dataStore.edit { it[Keys.AIM_ASSIST] = level.name }
    }
}
