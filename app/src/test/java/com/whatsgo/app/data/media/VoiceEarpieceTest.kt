package com.whatsgo.app.data.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceEarpieceTest {
    @Test fun twoValueSensorReadsNearAtZero() {
        assertTrue(isProximityNear(0f, 5f))
        assertFalse(isProximityNear(5f, 5f))
    }

    @Test fun centimetreSensorReadsNearUnderFiveCentimetres() {
        assertTrue(isProximityNear(3f, 10f))
        assertFalse(isProximityNear(8f, 10f))
        assertFalse(isProximityNear(10f, 10f))
    }

    @Test fun lightDropInALitRoomCountsAsNear() {
        val light = LightProximity()
        repeat(5) { assertFalse(light.update(200f)) }
        assertTrue(light.update(0f))
        assertFalse(light.update(150f))
    }

    @Test fun darkRoomNeverReadsNear() {
        val light = LightProximity()
        repeat(5) { assertFalse(light.update(3f)) }
        assertFalse(light.update(0f))
    }
}
