package org.openkiosk.bridge

import org.openkiosk.UrlPolicy

/** A capability delivered only to the main document, scoped to the configured origin. */
internal class BridgeAccess(val token: String) {
    fun allows(startUrl: String?, mainUrl: String?, callerUrl: String?, suppliedToken: String?): Boolean =
        suppliedToken == token && startUrl != null && mainUrl != null && callerUrl != null &&
            UrlPolicy.isAllowed(startUrl, mainUrl) && UrlPolicy.isAllowed(startUrl, callerUrl)
}
