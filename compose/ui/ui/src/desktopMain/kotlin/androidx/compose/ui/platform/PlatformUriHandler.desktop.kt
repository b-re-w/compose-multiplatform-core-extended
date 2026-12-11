/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.ui.platform

import androidx.compose.ui.internal.ExtendedAwt
import java.awt.Desktop
import java.net.URI

internal class DesktopUriHandler : UriHandler {
    override fun openUri(uri: String) {
        val desktop = Desktop.getDesktop()
        if (desktop.isSupported(Desktop.Action.BROWSE)) {
            desktop.browse(URI(uri))
        } else when (DesktopPlatform.Current) {
            DesktopPlatform.Linux -> CommandUriHandler().openUri(uri)
            DesktopPlatform.Windows, DesktopPlatform.MacOS ->
                throw UnsupportedOperationException(
                    "AWT doesn't support the BROWSE action on ${DesktopPlatform.Current}"
                )
            DesktopPlatform.Unknown ->
                throw UnsupportedOperationException("AWT doesn't support ${DesktopPlatform.Current}")
        }
    }
}

/**
 * Opening a link without the toolkit: the command each desktop answers with the program the
 * person chose. A process built with `compose.awt=false` uses this one, so that nothing on the
 * way from a clicked link names java.awt.Desktop (see [ExtendedAwt]).
 */
internal class CommandUriHandler : UriHandler {
    override fun openUri(uri: String) {
        val link = URI(uri).toString()
        val command = when (DesktopPlatform.Current) {
            DesktopPlatform.Linux -> arrayOf("xdg-open", link)
            DesktopPlatform.MacOS -> arrayOf("open", link)
            DesktopPlatform.Windows -> arrayOf("rundll32", "url.dll,FileProtocolHandler", link)
            DesktopPlatform.Unknown ->
                throw UnsupportedOperationException("No way to open a link on ${DesktopPlatform.Current}")
        }
        Runtime.getRuntime().exec(command)
    }
}

internal actual fun createPlatformUriHandler(): UriHandler =
    if (ExtendedAwt.available) DesktopUriHandler() else CommandUriHandler()
