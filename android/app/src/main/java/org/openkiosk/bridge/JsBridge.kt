package org.openkiosk.bridge

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import org.json.JSONObject
import org.openkiosk.Capabilities
import org.openkiosk.Settings
import org.openkiosk.command.Command
import org.openkiosk.command.CommandBus
import org.openkiosk.command.ErrorCode
import org.openkiosk.command.Outcome
import org.openkiosk.command.Parsed
import org.openkiosk.hardware.SecondaryScreen
import java.util.UUID

/**
 * Synchronous bridge using the WebView's prompt callback, which provides the
 * requesting page's URL. A random capability is injected only into the main
 * document's shim; both origins and the capability must match on every call.
 */
class JsBridge(
    private val context: Context,
    private val settings: Settings,
) : WebChromeClient() {
    private val access = BridgeAccess(UUID.randomUUID().toString())
    val shim: String get() = SHIM.replace("__OPEN_KIOSK_CAPABILITY__", access.token)

    override fun onJsPrompt(
        view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult,
    ): Boolean {
        val response = handlePrompt(view.url, url, message, defaultValue)
        if (response == null) result.cancel() else result.confirm(response)
        return true
    }

    internal fun handlePrompt(mainUrl: String?, callerUrl: String?, capability: String?, request: String?): String? {
        if (!settings.bridgeEnabled || !access.allows(settings.startUrl, mainUrl, callerUrl, capability)) return null
        val response = runCatching { dispatch(request.orEmpty()) }
            .getOrElse { Outcome.error(ErrorCode.UNAVAILABLE, "The bridge command failed") }
        return response.toJson().toString()
    }

    // Keep ordinary JavaScript dialogs suppressed, as when no chrome client is installed.
    override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.confirm()
        return true
    }

    override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.cancel()
        return true
    }

    override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
        result.confirm()
        return true
    }

    private fun dispatch(raw: String): Outcome {
        if (raw.length > MAX_REQUEST_CHARS) return Outcome.error(ErrorCode.PAYLOAD_TOO_LARGE, "The request is too large")
        val request = runCatching { JSONObject(raw) }.getOrNull()
            ?: return Outcome.error(ErrorCode.INVALID_ARGUMENT, "Expected a JSON object")
        return when (request.optString("method")) {
            "capabilities" -> capabilities()
            "command" -> {
                val payload = request.optJSONObject("payload")
                    ?: return Outcome.error(ErrorCode.INVALID_ARGUMENT, "payload must be a JSON object")
                command(request.optString("name"), payload)
            }
            "drawSecondaryScreen" -> drawSecondaryScreen(request.optString("dataUrl"))
            "setSecondaryBacklight" -> setSecondaryBacklight(request.optBoolean("on"))
            else -> Outcome.error(ErrorCode.UNKNOWN_COMMAND, "Unknown bridge method")
        }
    }

    private fun capabilities(): Outcome =
        Outcome.ok(Capabilities.detect(context).toJson().put("secondaryScreenEnabled", settings.secondaryScreenEnabled))

    private fun command(name: String, payload: JSONObject): Outcome {
        return when (val parsed = Command.parse(name, payload)) {
            is Parsed.Ok -> CommandBus.submit(parsed.command, "bridge")
            is Parsed.Invalid -> Outcome.error(ErrorCode.INVALID_ARGUMENT, parsed.message)
            Parsed.Unknown -> Outcome.error(ErrorCode.UNKNOWN_COMMAND, "Unknown command: $name")
        }
    }

    /** Draws a `data:image/png` or `data:image/jpeg` URL, as produced by `canvas.toDataURL()`. */
    private fun drawSecondaryScreen(dataUrl: String?): Outcome {
        val screen = secondaryScreen() ?: return unsupported()
        val match = DATA_URL.matchEntire(dataUrl.orEmpty())
            ?: return Outcome.error(ErrorCode.INVALID_ARGUMENT, "Expected a PNG or JPEG data URL")
        if (match.groupValues[1].length > MAX_IMAGE_BASE64) {
            return Outcome.error(ErrorCode.PAYLOAD_TOO_LARGE, "The image is too large")
        }
        val bytes = runCatching { Base64.decode(match.groupValues[1], Base64.DEFAULT) }.getOrNull()
            ?: return Outcome.error(ErrorCode.INVALID_ARGUMENT, "The image is not valid Base64")
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return Outcome.error(ErrorCode.INVALID_ARGUMENT, "The image could not be decoded")
        return try {
            if (screen.draw(bitmap)) Outcome.OK else Outcome.error(ErrorCode.UNAVAILABLE, "Writing to the screen failed")
        } finally {
            bitmap.recycle()
        }
    }

    private fun setSecondaryBacklight(on: Boolean): Outcome {
        val screen = secondaryScreen() ?: return unsupported()
        return if (screen.backlight(on)) Outcome.OK else Outcome.error(ErrorCode.UNSUPPORTED_CAPABILITY, "This screen has no controllable backlight")
    }

    private fun secondaryScreen(): SecondaryScreen? =
        if (settings.secondaryScreenEnabled) SecondaryScreen.detect() else null

    private fun unsupported() =
        Outcome.error(ErrorCode.UNSUPPORTED_CAPABILITY, "No secondary screen is available or it is disabled in settings")

    companion object {
        private const val MAX_REQUEST_CHARS = 750_000
        private const val MAX_IMAGE_BASE64 = 700_000
        private val DATA_URL = Regex("^data:image/(?:png|jpeg);base64,([A-Za-z0-9+/=\\s]+)$")

        /**
         * Injected into the main document after each page load. The capability
         * is held in the closure and never exposed as a global.
         */
        private const val SHIM = """
(function () {
  if (window.openKiosk || window !== window.top) return;
  var send = window.prompt.bind(window);
  function call(request) {
    var json = send('__OPEN_KIOSK_CAPABILITY__', JSON.stringify(request));
    if (json === null) { var denied = new Error('This page may not use the bridge'); denied.code = 'NOT_ALLOWED'; throw denied; }
    var r = JSON.parse(json); if (r.error) { var e = new Error(r.error.message); e.code = r.error.code; throw e; } return r.data;
  }
  window.openKiosk = {
    capabilities: function () { return call({method: 'capabilities'}); },
    command: function (name, payload) { return call({method: 'command', name: name, payload: payload || {}}); },
    secondaryScreen: {
      draw: function (canvas) { return call({method: 'drawSecondaryScreen', dataUrl: canvas.toDataURL('image/png')}); },
      backlight: function (on) { return call({method: 'setSecondaryBacklight', on: !!on}); }
    }
  };
  window.dispatchEvent(new Event('openkioskready'));
})();
"""
    }
}
