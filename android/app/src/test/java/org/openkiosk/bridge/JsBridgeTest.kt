package org.openkiosk.bridge

import android.webkit.WebView
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.openkiosk.Settings
import org.openkiosk.command.CommandBus
import org.openkiosk.command.CommandExecutor
import org.openkiosk.command.Outcome
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowJsPromptResult

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JsBridgeTest {
    private val dashboard = "https://dashboard.example:8123/"
    private lateinit var settings: Settings
    private lateinit var bridge: JsBridge
    private lateinit var capability: String

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        settings = Settings(context)
        settings.startUrl = dashboard
        settings.bridgeEnabled = true
        bridge = JsBridge(context, settings)
        capability = Regex("send\\('([a-f0-9-]+)'").find(bridge.shim)!!.groupValues[1]
    }

    private fun call(request: String): JSONObject =
        JSONObject(bridge.handlePrompt(dashboard, dashboard, capability, request)!!)

    @Test
    fun rejectsUntrustedPageMissingCapabilityAndDisabledBridge() {
        assertNull(bridge.handlePrompt(dashboard, "https://other.example/", capability, "{}"))
        assertNull(bridge.handlePrompt("https://other.example/", dashboard, capability, "{}"))
        assertNull(bridge.handlePrompt(dashboard, dashboard, "invalid", "{}"))
        settings.bridgeEnabled = false
        assertNull(bridge.handlePrompt(dashboard, dashboard, capability, "{}"))
    }

    @Test
    fun cancelsUntrustedAndOrdinaryPrompts() {
        val view = WebView(RuntimeEnvironment.getApplication())
        view.loadUrl(dashboard)
        val result = ShadowJsPromptResult.newInstance()
        assertTrue(bridge.onJsPrompt(view, dashboard, "ordinary prompt", null, result))
        assertTrue(shadowOf(result).wasCancelled())
        val confirm = ShadowJsPromptResult.newInstance()
        assertTrue(bridge.onJsConfirm(view, dashboard, "confirm", confirm))
        assertTrue(shadowOf(confirm).wasCancelled())
        val unload = ShadowJsPromptResult.newInstance()
        assertTrue(bridge.onJsBeforeUnload(view, dashboard, "unload", unload))
        assertTrue(shadowOf(unload).wasCancelled())
        view.destroy()
    }

    @Test
    fun validatesTypedRequestsAndLimits() {
        assertTrue(call("""{"method":"capabilities"}""").getBoolean("ok"))
        assertEquals("INVALID_ARGUMENT", call("not-json").getJSONObject("error").getString("code"))
        assertEquals("INVALID_ARGUMENT", call("""{"method":"command","payload":false}""").getJSONObject("error").getString("code"))
        assertEquals("UNKNOWN_COMMAND", call("""{"method":"missing"}""").getJSONObject("error").getString("code"))
        assertEquals("PAYLOAD_TOO_LARGE", call("x".repeat(750001)).getJSONObject("error").getString("code"))
        assertEquals("INVALID_ARGUMENT", call("""{"method":"command","name":"screen/brightness","payload":{}}""").getJSONObject("error").getString("code"))
        assertEquals("UNKNOWN_COMMAND", call("""{"method":"command","name":"fake","payload":{}}""").getJSONObject("error").getString("code"))
        assertEquals("UNSUPPORTED_CAPABILITY", call("""{"method":"drawSecondaryScreen","dataUrl":"data:image/png;base64,AAAA"}""").getJSONObject("error").getString("code"))
        assertEquals("UNSUPPORTED_CAPABILITY", call("""{"method":"setSecondaryBacklight","on":true}""").getJSONObject("error").getString("code"))
    }

    @Test
    fun routesValidCommandsToTheCommandBus() {
        val executor = CommandExecutor { Outcome.OK }
        CommandBus.attach(executor)
        try {
            assertTrue(call("""{"method":"command","name":"screen/brightness","payload":{"brightness":30}}""").getBoolean("ok"))
        } finally {
            CommandBus.detach(executor)
        }
    }
}
