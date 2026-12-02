package com.example

import com.example.game.BilliardPhysicsEngine
import com.example.game.PhysicsEventListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun physicsBreakShotScattersAndStopsCleanly() {
        val engine = BilliardPhysicsEngine()
        engine.resetRack()

        var collisions = 0
        val listener = object : PhysicsEventListener {
            override fun onBallCollision(intensity: Float) { collisions++ }
            override fun onCushionHit(intensity: Float) {}
            override fun onBallPocketed(ballId: Int) {}
        }

        engine.executeShot(angleRad = 0f, powerNormalized = 0.95f, cuePowerMult = 1f, spinX = 0f, spinY = 0f)
        var frames = 0
        while (engine.step(1f / 60f, listener) && frames < 1200) {
            frames++
        }

        assertTrue("Break shot should cause ball collisions", collisions > 3)
        assertNotNull("Cue ball should hit an object ball", engine.getFirstHitBallId())
        assertTrue("All balls should eventually settle", frames < 1200)
    }

    @Test
    fun physicsStateEncodingRoundTripPreservesPositions() {
        val src = BilliardPhysicsEngine()
        src.resetRack()
        val encoded = src.encodeState()

        val dst = BilliardPhysicsEngine()
        dst.applyEncodedState(encoded)
        for (i in 0 until 16) {
            assertEquals(src.balls[i].x, dst.balls[i].x, 0.002f)
            assertEquals(src.balls[i].z, dst.balls[i].z, 0.002f)
            assertEquals(src.balls[i].pocketed, dst.balls[i].pocketed)
        }
    }
}
