package com.example.game

import com.example.data.BotDifficulty
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

interface PhysicsEventListener {
    fun onBallCollision(intensity: Float)
    fun onCushionHit(intensity: Float)
    fun onBallPocketed(ballId: Int)
}

class BilliardPhysicsEngine {

    val balls: List<BallState> = List(16) { BallState(id = it) }

    // Active cue-ball spin for current shot
    private var activeSpinX = 0f
    private var activeSpinY = 0f
    private var firstHitBallId: Int? = null
    private var spinApplied = false
    private val shotPocketedIds = mutableListOf<Int>()
    private var cueBallScratched = false

    fun resetRack() {
        val r = BilliardConstants.BALL_RADIUS
        val spacing = r * 2.025f
        val rowDx = spacing * 0.8660254f // sqrt(3)/2
        val apexX = 0.52f

        // Cue ball
        resetBall(balls[0], -0.58f, 0f)

        // Standard 8-ball triangle arrangement: 1 at apex, 8 in center of row 3, corners solid + stripe
        val rackOrder = intArrayOf(
            1,
            9, 2,
            3, 8, 10,
            11, 4, 12, 5,
            6, 13, 7, 14, 15
        )
        var idx = 0
        for (row in 0 until 5) {
            val x = apexX + row * rowDx
            val startZ = -(row * spacing) * 0.5f
            for (col in 0..row) {
                val ballId = rackOrder[idx++]
                val z = startZ + col * spacing
                // Tiny deterministic micro-jitter for natural break dispersion
                val jx = (Random.nextFloat() - 0.5f) * 0.0006f
                val jz = (Random.nextFloat() - 0.5f) * 0.0006f
                resetBall(balls[ballId], x + jx, z + jz)
            }
        }
        clearShotTracking()
    }

    private fun resetBall(b: BallState, x: Float, z: Float) {
        b.x = x
        b.y = BilliardConstants.BALL_RADIUS
        b.z = z
        b.vx = 0f
        b.vz = 0f
        b.pocketed = false
        b.pocketAnim = 0f
        b.qw = 1f
        b.qx = Random.nextFloat() * 0.3f
        b.qy = Random.nextFloat() * 0.6f
        b.qz = Random.nextFloat() * 0.3f
        normalizeQuat(b)
    }

    fun clearShotTracking() {
        firstHitBallId = null
        spinApplied = false
        shotPocketedIds.clear()
        cueBallScratched = false
        activeSpinX = 0f
        activeSpinY = 0f
    }

    fun executeShot(angleRad: Float, powerNormalized: Float, cuePowerMult: Float, spinX: Float, spinY: Float) {
        clearShotTracking()
        val cue = balls[0]
        if (cue.pocketed) {
            respawnCueBallSafe()
        }
        val maxSpeed = 9.8f * cuePowerMult
        val clamped = powerNormalized.coerceIn(0.06f, 1.0f)
        // Smooth power curve: soft touch at low power, explosive break at max power
        val speed = (0.06f + clamped * clamped * 0.94f) * maxSpeed
        cue.vx = cos(angleRad) * speed
        cue.vz = sin(angleRad) * speed
        activeSpinX = spinX.coerceIn(-1f, 1f)
        activeSpinY = spinY.coerceIn(-1f, 1f)
    }

    /**
     * Advances physics by dt seconds using 8 sub-steps.
     * Returns true while any ball is still moving or animating into a pocket.
     */
    fun step(dt: Float, listener: PhysicsEventListener?): Boolean {
        val clampedDt = dt.coerceIn(0.001f, 0.033f)
        val subSteps = 8
        val subDt = clampedDt / subSteps
        val r = BilliardConstants.BALL_RADIUS
        val minDist = r * 2f

        for (stepIdx in 0 until subSteps) {
            // 1. Integrate positions & rolling rotation
            for (b in balls) {
                if (b.pocketed) continue
                val speed = hypot(b.vx, b.vz)
                if (speed > 0f) {
                    val dx = b.vx * subDt
                    val dz = b.vz * subDt
                    b.x += dx
                    b.z += dz
                    applyRollQuaternion(b, hypot(dx, dz), dx, dz)

                    // Time-consistent felt drag + linear rolling resistance
                    val viscousFactor = (1f - 0.58f * subDt).coerceIn(0.90f, 1f)
                    b.vx *= viscousFactor
                    b.vz *= viscousFactor
                    val linearDecel = 0.46f * subDt
                    val newSpeed = hypot(b.vx, b.vz)
                    if (newSpeed <= linearDecel || newSpeed < 0.015f) {
                        b.vx = 0f
                        b.vz = 0f
                    } else {
                        val scale = (newSpeed - linearDecel) / newSpeed
                        b.vx *= scale
                        b.vz *= scale
                    }
                }
            }

            // 2. Apply follow / draw spin gradually after cue ball hits first object ball
            if (firstHitBallId != null && !spinApplied) {
                spinApplied = true
                val cue = balls[0]
                if (!cue.pocketed && abs(activeSpinY) > 0.08f) {
                    // Push or pull along original cue impact normal
                    val hitBall = balls[firstHitBallId!!]
                    val dx = hitBall.x - cue.x
                    val dz = hitBall.z - cue.z
                    val d = hypot(dx, dz).coerceAtLeast(0.001f)
                    val nx = dx / d
                    val nz = dz / d
                    val spinImpulse = activeSpinY * 1.45f
                    cue.vx += nx * spinImpulse
                    cue.vz += nz * spinImpulse
                }
            }

            // 3. Ball-to-ball elastic collisions
            for (i in 0 until balls.size) {
                val a = balls[i]
                if (a.pocketed) continue
                for (j in i + 1 until balls.size) {
                    val b = balls[j]
                    if (b.pocketed) continue

                    val dx = b.x - a.x
                    val dz = b.z - a.z
                    val distSq = dx * dx + dz * dz
                    if (distSq < minDist * minDist) {
                        val dist = sqrt(distSq).coerceAtLeast(0.0001f)
                        val nx = dx / dist
                        val nz = dz / dist

                        // Positional correction so balls never overlap
                        val overlap = (minDist - dist) * 0.505f
                        a.x -= nx * overlap
                        a.z -= nz * overlap
                        b.x += nx * overlap
                        b.z += nz * overlap

                        // Relative velocity along normal
                        val rvx = a.vx - b.vx
                        val rvz = a.vz - b.vz
                        val velAlongNormal = rvx * nx + rvz * nz
                        if (velAlongNormal > 0f) {
                            val restitution = 0.96f
                            val jImpulse = (1f + restitution) * 0.5f * velAlongNormal
                            a.vx -= jImpulse * nx
                            a.vz -= jImpulse * nz
                            b.vx += jImpulse * nx
                            b.vz += jImpulse * nz

                            if (a.id == 0 && firstHitBallId == null) {
                                firstHitBallId = b.id
                            } else if (b.id == 0 && firstHitBallId == null) {
                                firstHitBallId = a.id
                            }

                            if (velAlongNormal > 0.04f) {
                                listener?.onBallCollision((velAlongNormal / 3.2f).coerceIn(0.08f, 1.0f))
                            }
                        }
                    }
                }
            }

            // 4. Pocket capture & Cushion collisions
            for (b in balls) {
                if (b.pocketed) continue

                var captured = false
                for (p in BilliardConstants.POCKETS) {
                    val pd = hypot(b.x - p.x, b.z - p.z)
                    if (pd < p.radius) {
                        b.pocketed = true
                        b.vx = 0f
                        b.vz = 0f
                        b.pocketAnim = 0.01f
                        b.pocketTargetX = p.x
                        b.pocketTargetZ = p.z
                        if (b.id == 0) {
                            cueBallScratched = true
                        } else {
                            shotPocketedIds.add(b.id)
                        }
                        listener?.onBallPocketed(b.id)
                        captured = true
                        break
                    }
                }
                if (captured) continue

                // Check if near pocket mouth so we don't prematurely bounce a ball entering a pocket
                val nearMouth = BilliardConstants.POCKETS.any { p ->
                    hypot(b.x - p.x, b.z - p.z) < p.radius * 1.48f
                }

                val maxX = BilliardConstants.HALF_W - r
                val maxZ = BilliardConstants.HALF_H - r
                val restitution = 0.84f

                if (!nearMouth) {
                    var hitRail = false
                    var impactSpeed = 0f
                    if (b.x < -maxX) {
                        b.x = -maxX
                        impactSpeed = abs(b.vx)
                        b.vx = abs(b.vx) * restitution
                        if (b.id == 0) b.vz += activeSpinX * 0.25f
                        hitRail = true
                    } else if (b.x > maxX) {
                        b.x = maxX
                        impactSpeed = abs(b.vx)
                        b.vx = -abs(b.vx) * restitution
                        if (b.id == 0) b.vz -= activeSpinX * 0.25f
                        hitRail = true
                    }

                    if (b.z < -maxZ) {
                        b.z = -maxZ
                        impactSpeed = maxOf(impactSpeed, abs(b.vz))
                        b.vz = abs(b.vz) * restitution
                        if (b.id == 0) b.vx -= activeSpinX * 0.25f
                        hitRail = true
                    } else if (b.z > maxZ) {
                        b.z = maxZ
                        impactSpeed = maxOf(impactSpeed, abs(b.vz))
                        b.vz = -abs(b.vz) * restitution
                        if (b.id == 0) b.vx += activeSpinX * 0.25f
                        hitRail = true
                    }

                    if (hitRail && impactSpeed > 0.05f) {
                        listener?.onCushionHit((impactSpeed / 3.0f).coerceIn(0.08f, 1.0f))
                    }
                } else {
                    // Gentle funnel toward pocket throat + outer safety clamp
                    val outerX = BilliardConstants.HALF_W + 0.015f
                    val outerZ = BilliardConstants.HALF_H + 0.015f
                    if (b.x < -outerX) { b.x = -outerX; b.vx = abs(b.vx) * 0.5f }
                    if (b.x > outerX) { b.x = outerX; b.vx = -abs(b.vx) * 0.5f }
                    if (b.z < -outerZ) { b.z = -outerZ; b.vz = abs(b.vz) * 0.5f }
                    if (b.z > outerZ) { b.z = outerZ; b.vz = -abs(b.vz) * 0.5f }
                }
            }
        }

        // 5. Animate pocketed balls dropping down
        var anyAnimating = false
        for (b in balls) {
            if (b.pocketed && b.pocketAnim > 0f && b.pocketAnim < 1f) {
                b.pocketAnim = (b.pocketAnim + clampedDt * 3.4f).coerceAtMost(1f)
                b.x += (b.pocketTargetX - b.x) * (clampedDt * 9f).coerceAtMost(1f)
                b.z += (b.pocketTargetZ - b.z) * (clampedDt * 9f).coerceAtMost(1f)
                b.y = BilliardConstants.BALL_RADIUS - b.pocketAnim * 0.14f
                anyAnimating = true
            } else if (!b.pocketed && (b.vx != 0f || b.vz != 0f)) {
                anyAnimating = true
            }
        }
        return anyAnimating
    }

    fun getFirstHitBallId(): Int? = firstHitBallId
    fun getShotPocketedIds(): List<Int> = shotPocketedIds.toList()
    fun didCueBallScratch(): Boolean = cueBallScratched

    fun isPositionFreeForCueBall(x: Float, z: Float): Boolean {
        val r = BilliardConstants.BALL_RADIUS
        val maxX = BilliardConstants.HALF_W - r - 0.01f
        val maxZ = BilliardConstants.HALF_H - r - 0.01f
        if (x < -maxX || x > maxX || z < -maxZ || z > maxZ) return false
        val minDist = r * 2.08f
        for (i in 1 until balls.size) {
            val b = balls[i]
            if (!b.pocketed && hypot(b.x - x, b.z - z) < minDist) {
                return false
            }
        }
        return true
    }

    fun respawnCueBallSafe() {
        val cue = balls[0]
        cue.pocketed = false
        cue.pocketAnim = 0f
        cue.vx = 0f
        cue.vz = 0f
        cue.y = BilliardConstants.BALL_RADIUS
        // Try head spot then scan nearby
        val candidates = listOf(
            Vec2(-0.58f, 0f),
            Vec2(-0.45f, 0f),
            Vec2(-0.70f, 0f),
            Vec2(-0.58f, 0.18f),
            Vec2(-0.58f, -0.18f),
            Vec2(0f, 0f)
        )
        for (c in candidates) {
            if (isPositionFreeForCueBall(c.x, c.z)) {
                cue.x = c.x
                cue.z = c.z
                return
            }
        }
        // Fallback grid scan
        var tx = -0.8f
        while (tx <= 0.8f) {
            var tz = -0.35f
            while (tz <= 0.35f) {
                if (isPositionFreeForCueBall(tx, tz)) {
                    cue.x = tx
                    cue.z = tz
                    return
                }
                tz += 0.08f
            }
            tx += 0.08f
        }
        cue.x = -0.58f
        cue.z = 0f
    }

    fun computeAimGuide(angleRad: Float, maxLengthFactor: Float): AimGuideResult {
        val cue = balls[0]
        val dx = cos(angleRad)
        val dz = sin(angleRad)
        val r = BilliardConstants.BALL_RADIUS
        val hitDist = r * 2f

        var closestT = 2.6f
        var hitBall: BallState? = null

        // Ray-circle intersection against all active balls
        for (i in 1 until balls.size) {
            val b = balls[i]
            if (b.pocketed) continue
            val ocX = cue.x - b.x
            val ocZ = cue.z - b.z
            val proj = -(ocX * dx + ocZ * dz)
            if (proj <= 0f) continue
            val perpSq = (ocX * ocX + ocZ * ocZ) - proj * proj
            val radiusSq = hitDist * hitDist
            if (perpSq < radiusSq) {
                val thc = sqrt((radiusSq - perpSq).coerceAtLeast(0f))
                val t = proj - thc
                if (t > 0.005f && t < closestT) {
                    closestT = t
                    hitBall = b
                }
            }
        }

        // Ray-rail intersection
        val maxX = BilliardConstants.HALF_W - r
        val maxZ = BilliardConstants.HALF_H - r
        if (dx > 0.0001f) {
            val tx = (maxX - cue.x) / dx
            if (tx > 0f && tx < closestT) {
                closestT = tx; hitBall = null
            }
        } else if (dx < -0.0001f) {
            val tx = (-maxX - cue.x) / dx
            if (tx > 0f && tx < closestT) {
                closestT = tx; hitBall = null
            }
        }
        if (dz > 0.0001f) {
            val tz = (maxZ - cue.z) / dz
            if (tz > 0f && tz < closestT) {
                closestT = tz; hitBall = null
            }
        } else if (dz < -0.0001f) {
            val tz = (-maxZ - cue.z) / dz
            if (tz > 0f && tz < closestT) {
                closestT = tz; hitBall = null
            }
        }

        val cappedT = closestT.coerceAtMost(0.42f + maxLengthFactor * 1.45f)
        val endX = cue.x + dx * cappedT
        val endZ = cue.z + dz * cappedT

        if (hitBall != null && cappedT >= closestT - 0.001f) {
            val tx = hitBall.x - endX
            val tz = hitBall.z - endZ
            val len = hypot(tx, tz).coerceAtLeast(0.001f)
            return AimGuideResult(
                startX = cue.x,
                startZ = cue.z,
                endX = endX,
                endZ = endZ,
                hitBallId = hitBall.id,
                targetDirX = tx / len,
                targetDirZ = tz / len,
                hasTargetDir = true
            )
        }

        return AimGuideResult(
            startX = cue.x,
            startZ = cue.z,
            endX = endX,
            endZ = endZ,
            hitBallId = null,
            targetDirX = 0f,
            targetDirZ = 0f,
            hasTargetDir = false
        )
    }

    fun chooseBotShot(botGroup: BallGroup, difficulty: BotDifficulty): Pair<Float, Float> {
        val cue = balls[0]
        val r = BilliardConstants.BALL_RADIUS
        val validTargets = getValidTargetBalls(botGroup)
        if (validTargets.isEmpty()) return 0f to 0.5f

        var bestScore = -1f
        var bestAngle = 0f
        var bestPower = 0.6f

        for (target in validTargets) {
            for (pocket in BilliardConstants.POCKETS) {
                val pDx = pocket.x - target.x
                val pDz = pocket.z - target.z
                val pDist = hypot(pDx, pDz).coerceAtLeast(0.01f)
                val pNx = pDx / pDist
                val pNz = pDz / pDist

                // Ghost ball position
                val gx = target.x - pNx * (r * 2.02f)
                val gz = target.z - pNz * (r * 2.02f)
                if (abs(gx) > BilliardConstants.HALF_W - r || abs(gz) > BilliardConstants.HALF_H - r) continue

                val cDx = gx - cue.x
                val cDz = gz - cue.z
                val cDist = hypot(cDx, cDz).coerceAtLeast(0.01f)
                val cNx = cDx / cDist
                val cNz = cDz / cDist

                val cutAlignment = cNx * pNx + cNz * pNz
                if (cutAlignment < 0.24f) continue

                if (!isLineClear(cue.x, cue.z, gx, gz, skipId1 = 0, skipId2 = target.id)) continue
                if (!isLineClear(target.x, target.z, pocket.x, pocket.z, skipId1 = target.id, skipId2 = -1)) continue

                val score = cutAlignment * 2.0f - (cDist + pDist) * 0.45f
                if (score > bestScore) {
                    bestScore = score
                    bestAngle = atan2(cDz, cDx)
                    bestPower = (0.42f + (cDist + pDist) * 0.22f).coerceIn(0.40f, 0.86f)
                }
            }
        }

        if (bestScore < 0f) {
            // Fallback: shoot directly at closest legal ball
            val closest = validTargets.minByOrNull { hypot(it.x - cue.x, it.z - cue.z) } ?: validTargets.first()
            bestAngle = atan2(closest.z - cue.z, closest.x - cue.x)
            bestPower = 0.62f
        }

        val noiseRad = ((Random.nextFloat() - 0.5f) * 2f * difficulty.errorDeg * PI / 180.0).toFloat()
        return (bestAngle + noiseRad) to bestPower
    }

    private fun getValidTargetBalls(group: BallGroup): List<BallState> {
        val active = balls.filter { it.id != 0 && !it.pocketed }
        return when (group) {
            BallGroup.NONE -> active.filter { it.id != 8 }.ifEmpty { active }
            BallGroup.SOLIDS -> active.filter { it.id in 1..7 }.ifEmpty { active.filter { it.id == 8 } }
            BallGroup.STRIPES -> active.filter { it.id in 9..15 }.ifEmpty { active.filter { it.id == 8 } }
        }
    }

    private fun isLineClear(x1: Float, z1: Float, x2: Float, z2: Float, skipId1: Int, skipId2: Int): Boolean {
        val dx = x2 - x1
        val dz = z2 - z1
        val len = hypot(dx, dz).coerceAtLeast(0.001f)
        val nx = dx / len
        val nz = dz / len
        val clearance = BilliardConstants.BALL_RADIUS * 2.02f

        for (b in balls) {
            if (b.pocketed || b.id == skipId1 || b.id == skipId2) continue
            val bx = b.x - x1
            val bz = b.z - z1
            val proj = bx * nx + bz * nz
            if (proj <= 0f || proj >= len) continue
            val perp = abs(bx * (-nz) + bz * nx)
            if (perp < clearance) return false
        }
        return true
    }

    private fun applyRollQuaternion(b: BallState, dist: Float, dx: Float, dz: Float) {
        if (dist < 1e-6f) return
        val angle = dist / BilliardConstants.BALL_RADIUS
        // Roll axis perpendicular to movement on XZ plane: (dz, 0, -dx)
        val ax = dz / dist
        val az = -dx / dist
        val half = angle * 0.5f
        val s = sin(half)
        val dw = cos(half)
        val dqx = ax * s
        val dqz = az * s

        // Multiply q = delta * q
        val nw = dw * b.qw - dqx * b.qx - dqz * b.qz
        val nx = dw * b.qx + dqx * b.qw + dqz * b.qy
        val ny = dw * b.qy - dqx * b.qz + dqz * b.qx
        val nz = dw * b.qz + dqx * b.qy + dqz * b.qw
        b.qw = nw; b.qx = nx; b.qy = ny; b.qz = nz
        normalizeQuat(b)
    }

    private fun normalizeQuat(b: BallState) {
        val len = sqrt(b.qw * b.qw + b.qx * b.qx + b.qy * b.qy + b.qz * b.qz).coerceAtLeast(1e-6f)
        b.qw /= len; b.qx /= len; b.qy /= len; b.qz /= len
    }

    /** Compact network serialization of all 16 balls (x, z, y, pocketed, qw..qz) */
    fun encodeState(): String {
        val sb = StringBuilder(420)
        for (i in balls.indices) {
            val b = balls[i]
            if (i > 0) sb.append(';')
            sb.append(
                "${fmt(b.x)},${fmt(b.y)},${fmt(b.z)},${if (b.pocketed) 1 else 0}," +
                    "${fmt(b.qw)},${fmt(b.qx)},${fmt(b.qy)},${fmt(b.qz)}"
            )
        }
        return sb.toString()
    }

    fun applyEncodedState(data: String) {
        val parts = data.split(';')
        if (parts.size != 16) return
        for (i in 0 until 16) {
            val f = parts[i].split(',')
            if (f.size < 8) continue
            val b = balls[i]
            b.x = f[0].toFloatOrNull() ?: b.x
            b.y = f[1].toFloatOrNull() ?: b.y
            b.z = f[2].toFloatOrNull() ?: b.z
            b.pocketed = f[3] == "1"
            b.qw = f[4].toFloatOrNull() ?: b.qw
            b.qx = f[5].toFloatOrNull() ?: b.qx
            b.qy = f[6].toFloatOrNull() ?: b.qy
            b.qz = f[7].toFloatOrNull() ?: b.qz
        }
    }

    private fun fmt(v: Float): String = ((v * 1000f).toInt() / 1000f).toString()
}
