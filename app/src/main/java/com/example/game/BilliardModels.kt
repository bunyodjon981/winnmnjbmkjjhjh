package com.example.game

enum class GameMode {
    BOT,
    WIFI_HOST,
    WIFI_CLIENT
}

enum class GamePhase {
    AIMING,
    SHOOTING_ANIM,
    SIMULATING,
    BALL_IN_HAND,
    GAME_OVER
}

enum class BallGroup(val labelUz: String) {
    NONE("Ochiq stol"),
    SOLIDS("Toʻliq (1-7)"),
    STRIPES("Yoʻl-yoʻl (9-15)")
}

data class Vec2(val x: Float, val z: Float)

data class Pocket(val x: Float, val z: Float, val radius: Float, val isCorner: Boolean)

class BallState(
    val id: Int, // 0 = cue ball, 1..7 = solids, 8 = 8-ball, 9..15 = stripes
    var x: Float = 0f,
    var y: Float = BilliardConstants.BALL_RADIUS,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var pocketed: Boolean = false,
    var pocketAnim: Float = 0f,
    var pocketTargetX: Float = 0f,
    var pocketTargetZ: Float = 0f,
    // Unit quaternion (w, x, y, z) for 3D rolling orientation
    var qw: Float = 1f,
    var qx: Float = 0f,
    var qy: Float = 0f,
    var qz: Float = 0f
)

data class PlayerInfo(
    val id: Int,
    val name: String,
    val isBot: Boolean = false,
    val isHost: Boolean = false,
    val score: Int = 0,
    val group: BallGroup = BallGroup.NONE,
    val pocketedCount: Int = 0
)

data class AimGuideResult(
    val startX: Float,
    val startZ: Float,
    val endX: Float,
    val endZ: Float,
    val hitBallId: Int?,
    val targetDirX: Float,
    val targetDirZ: Float,
    val hasTargetDir: Boolean
)

object BilliardConstants {
    const val HALF_W = 1.12f
    const val HALF_H = 0.56f
    const val BALL_RADIUS = 0.031f
    const val RAIL_THICKNESS = 0.095f
    const val CUSHION_HEIGHT = 0.042f

    val POCKETS = listOf(
        Pocket(-HALF_W + 0.022f, -HALF_H + 0.022f, 0.066f, true),
        Pocket(HALF_W - 0.022f, -HALF_H + 0.022f, 0.066f, true),
        Pocket(-HALF_W + 0.022f, HALF_H - 0.022f, 0.066f, true),
        Pocket(HALF_W - 0.022f, HALF_H - 0.022f, 0.066f, true),
        Pocket(0f, -HALF_H - 0.004f, 0.060f, false),
        Pocket(0f, HALF_H + 0.004f, 0.060f, false)
    )
}
