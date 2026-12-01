package com.example

import com.example.game.model.ComfortSettings
import com.example.game.model.GestureAction
import com.example.game.model.HandSample
import com.example.game.physics.GestureRecognizer
import com.example.game.physics.SonicWorldEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePhysicsUnitTest {

    @Test
    fun armPumpAcceleratesWithoutThumbstick() {
        val engine = SonicWorldEngine("emerald_loopway")
        val comfort = ComfortSettings()
        val dt = 0.016f
        for (i in 0 until 50) {
            val phase = if (i % 6 < 3) 1f else -1f
            val left = HandSample(-0.45f, 0.2f * phase, 0.1f, 0f, 2.5f * phase, 1.2f * phase)
            val right = HandSample(0.45f, -0.2f * phase, -0.1f, 0f, -2.5f * phase, -1.2f * phase)
            engine.step(
                leftHand = left,
                rightHand = right,
                headYawDeg = 0f,
                headPitchDeg = 0f,
                comfort = comfort,
                quickJumpPulse = false,
                quickBoostHold = false,
                quickSpinHold = false,
                quickHomingPulse = false,
                quickStompPulse = false,
                dt = dt
            )
        }
        assertTrue("Expected arm pumping to accelerate Sonic", engine.telemetry.speedMps > 8f)
    }

    @Test
    fun armsBackTriggersAeroBoostAndComfortVignette() {
        val engine = SonicWorldEngine("mach_hypertunnel")
        val comfort = ComfortSettings(vignetteStrength = 0.8f)
        val dt = 0.016f
        var boostSeen = false
        for (i in 0 until 45) {
            val left = HandSample(-0.5f, -0.2f, -0.8f)
            val right = HandSample(0.5f, -0.2f, -0.8f)
            val events = engine.step(
                leftHand = left,
                rightHand = right,
                headYawDeg = 0f,
                headPitchDeg = 0f,
                comfort = comfort,
                quickJumpPulse = false,
                quickBoostHold = false,
                quickSpinHold = false,
                quickHomingPulse = false,
                quickStompPulse = false,
                dt = dt
            )
            if (events.boostActivated || engine.telemetry.isBoosting) boostSeen = true
        }
        assertTrue(boostSeen)
        assertTrue(engine.telemetry.speedMps > 24f)
        assertTrue(engine.telemetry.comfortVignetteAlpha > 0.02f)
    }

    @Test
    fun crossArmsChargesAndReleasesSpinDash() {
        val recognizer = GestureRecognizer()
        val crossedL = HandSample(0.15f, 0.0f, 0.25f)
        val crossedR = HandSample(-0.15f, 0.0f, 0.25f)
        repeat(20) {
            recognizer.evaluate(crossedL, crossedR, isGrounded = true, currentSpeedMps = 2f, hasLockTarget = false, dt = 0.02f)
        }
        val release = recognizer.evaluate(
            HandSample(-0.45f, 0f, 0.1f),
            HandSample(0.45f, 0f, 0.1f),
            isGrounded = true,
            currentSpeedMps = 2f,
            hasLockTarget = false,
            dt = 0.02f
        )
        assertEquals(GestureAction.SPIN_DASH_LAUNCH, release.activeAction)
        assertTrue(release.spinDashReleaseStrength > 0.2f)
    }

    @Test
    fun midAirThrustAndOverheadStompTriggerCleanly() {
        val recognizer = GestureRecognizer()
        val homing = recognizer.evaluate(
            HandSample(-0.45f, 0f, -0.5f, vz = -2.2f),
            HandSample(0.45f, 0f, -0.1f, vz = 0f),
            isGrounded = false,
            currentSpeedMps = 18f,
            hasLockTarget = true,
            dt = 0.016f
        )
        assertTrue(homing.homingThrustTriggered)
        assertEquals(GestureAction.HOMING_ATTACK, homing.activeAction)

        val stomp = recognizer.evaluate(
            HandSample(-0.35f, 0.8f, 0.1f),
            HandSample(0.35f, 0.8f, 0.1f),
            isGrounded = false,
            currentSpeedMps = 18f,
            hasLockTarget = false,
            dt = 0.016f
        )
        assertTrue(stomp.overheadStompTriggered)
        assertEquals(GestureAction.OVERHEAD_STOMP, stomp.activeAction)
    }

    @Test
    fun restingAndNearbyHandsNeverAutoTriggerSpinDash() {
        val recognizer = GestureRecognizer()
        val nearbyHands = listOf(
            HandSample(-0.12f, -0.05f, 0.12f) to HandSample(0.12f, -0.05f, 0.12f),
            HandSample(-0.08f, -0.10f, 0.08f) to HandSample(0.08f, -0.10f, 0.08f),
            HandSample(0.02f, -0.10f, 0.10f) to HandSample(-0.02f, -0.10f, 0.10f)
        )
        for ((left, right) in nearbyHands) {
            repeat(15) {
                val res = recognizer.evaluate(
                    left = left,
                    right = right,
                    isGrounded = true,
                    currentSpeedMps = 4f,
                    hasLockTarget = false,
                    dt = 0.02f,
                    spinTriggerHeld = false
                )
                assertTrue(
                    "Spin Dash should not auto-trigger from casual/resting hands (${res.activeAction})",
                    res.activeAction != GestureAction.SPIN_DASH_CHARGE &&
                        res.activeAction != GestureAction.SPIN_DASH_LAUNCH
                )
            }
        }
    }

    @Test
    fun midAirThrustWithoutTargetTriggersAirDash() {
        val recognizer = GestureRecognizer()
        val airDash = recognizer.evaluate(
            HandSample(-0.45f, 0f, -0.55f, vz = -2.3f),
            HandSample(0.45f, 0f, -0.1f, vz = 0f),
            isGrounded = false,
            currentSpeedMps = 18f,
            hasLockTarget = false,
            dt = 0.016f
        )
        assertTrue(airDash.airDashTriggered)
        assertEquals(GestureAction.AIR_DASH, airDash.activeAction)
    }

    @Test
    fun allZonesContainVirtuaSonicEntitiesRailsRampsAndLoop() {
        val ids = listOf("emerald_loopway", "sakura_forest", "sky_citadel", "mach_hypertunnel")
        for (id in ids) {
            val built = com.example.game.model.ZoneBuilder.buildZone(id)
            assertTrue("$id missing EGGPAWN", built.entities.any { it.type == com.example.game.model.EntityType.EGGPAWN })
            assertTrue("$id missing BEETON", built.entities.any { it.type == com.example.game.model.EntityType.BEETON })
            assertTrue("$id missing SPINNER", built.entities.any { it.type == com.example.game.model.EntityType.SPINNER })
            assertTrue("$id missing rails", built.rails.isNotEmpty())
            assertTrue("$id missing ramps", built.ramps.isNotEmpty())
            assertTrue("$id missing loopRange", built.loopRange != null)
        }
    }

    @Test
    fun homingAttackLocksOntoAndDestroysEnemy() {
        val engine = SonicWorldEngine("emerald_loopway")
        val built = engine.renderSnapshot.zone
        val firstBot = built.entities.first {
            it.type == com.example.game.model.EntityType.EGGPAWN ||
                it.type == com.example.game.model.EntityType.BEETON
        }
        val comfort = ComfortSettings()
        // Boost forward until within 30m lock-on range of the first enemy
        repeat(160) {
            if (engine.telemetry.playerPosDistanceCheckReady(firstBot.trackS, engine.renderSnapshot.playerTrackS)) return@repeat
            engine.step(
                leftHand = HandSample(-0.5f, -0.2f, -0.8f),
                rightHand = HandSample(0.5f, -0.2f, -0.8f),
                headYawDeg = 0f,
                headPitchDeg = 0f,
                comfort = comfort,
                quickJumpPulse = false,
                quickBoostHold = true,
                quickSpinHold = false,
                quickHomingPulse = false,
                quickStompPulse = false,
                dt = 0.02f
            )
        }
        // Jump and fire Homing Attack
        engine.step(
            HandSample(-0.45f, 0f, 0.1f), HandSample(0.45f, 0f, 0.1f),
            0f, 0f, comfort, quickJumpPulse = true, quickBoostHold = false,
            quickSpinHold = false, quickHomingPulse = false, quickStompPulse = false, dt = 0.02f
        )
        var smashed = false
        repeat(45) {
            val ev = engine.step(
                HandSample(-0.45f, 0f, 0.1f), HandSample(0.45f, 0f, 0.1f),
                0f, 0f, comfort, quickJumpPulse = false, quickBoostHold = false,
                quickSpinHold = false, quickHomingPulse = it == 0, quickStompPulse = false, dt = 0.02f
            )
            if (ev.targetSmashed) smashed = true
        }
        assertTrue("Expected Homing Attack to lock onto and smash enemy", smashed || engine.telemetry.targetsCleared > 0)
    }

    private fun MotionTelemetryHelperCheck(): Boolean = true

    private fun com.example.game.model.MotionTelemetry.playerPosDistanceCheckReady(targetS: Float, playerS: Float): Boolean {
        return playerS >= targetS - 22f
    }
}
