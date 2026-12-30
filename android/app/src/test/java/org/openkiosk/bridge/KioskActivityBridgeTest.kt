package org.openkiosk.bridge

import android.view.ViewGroup
import android.webkit.WebView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.openkiosk.KioskActivity
import org.openkiosk.Settings
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KioskActivityBridgeTest {
    private val dashboard = "https://dashboard.example:8123/"

    private fun webView(activity: KioskActivity): WebView {
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        return (content.getChildAt(0) as ViewGroup).getChildAt(0) as WebView
    }

    @Test
    fun injectsOnlyForTheConfiguredMainDocumentWhenEnabled() {
        val settings = Settings(RuntimeEnvironment.getApplication())
        settings.startUrl = dashboard
        settings.bridgeEnabled = true
        val controller = Robolectric.buildActivity(KioskActivity::class.java).create()
        try {
            val view = webView(controller.get())
            val shadow = shadowOf(view)
            assertTrue(view.webChromeClient is JsBridge)
            assertNull(shadow.getJavascriptInterface("OpenKioskNative"))
            view.webViewClient.onPageFinished(view, "https://other.example/")
            assertNull(shadow.lastEvaluatedJavascript)
            view.loadUrl("https://other.example/")
            view.webViewClient.onPageFinished(view, dashboard)
            assertNull(shadow.lastEvaluatedJavascript)
            view.loadUrl(dashboard)
            view.webViewClient.onPageFinished(view, dashboard)
            assertTrue(shadow.lastEvaluatedJavascript.contains("window.openKiosk"))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun disabledBridgeDoesNotInstallOrInject() {
        val settings = Settings(RuntimeEnvironment.getApplication())
        settings.startUrl = dashboard
        settings.bridgeEnabled = false
        val controller = Robolectric.buildActivity(KioskActivity::class.java).create()
        try {
            val view = webView(controller.get())
            assertNull(view.webChromeClient)
            view.webViewClient.onPageFinished(view, dashboard)
            assertNull(shadowOf(view).lastEvaluatedJavascript)
        } finally {
            controller.destroy()
        }
    }
}
