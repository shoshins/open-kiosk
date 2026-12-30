package org.openkiosk.bridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeAccessTest {
    private val access = BridgeAccess("test-capability")
    private val dashboard = "https://dashboard.example:8123/"

    @Test
    fun allowsMatchingOriginAndCapability() {
        assertTrue(access.allows(dashboard, dashboard, "https://dashboard.example:8123/page", access.token))
    }

    @Test
    fun rejectsCrossOriginFramesAndNavigation() {
        assertFalse(access.allows(dashboard, dashboard, "https://other.example:8123/", access.token))
        assertFalse(access.allows(dashboard, "https://other.example:8123/", dashboard, access.token))
        assertFalse(access.allows(dashboard, dashboard, "https://dashboard.example:8124/", access.token))
        assertFalse(access.allows(dashboard, dashboard, "http://dashboard.example:8123/", access.token))
    }

    @Test
    fun rejectsMissingOrIncorrectCapabilityAndOrigin() {
        assertFalse(access.allows(dashboard, dashboard, dashboard, "wrong"))
        assertFalse(access.allows(dashboard, dashboard, dashboard, null))
        assertFalse(access.allows(dashboard, dashboard, null, access.token))
        assertFalse(access.allows(dashboard, null, dashboard, access.token))
        assertFalse(access.allows(null, dashboard, dashboard, access.token))
        assertFalse(access.allows(dashboard, dashboard, "about:blank", access.token))
    }
}
