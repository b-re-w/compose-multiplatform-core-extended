package org.thisisthepy.compose.adaptive

import org.thisisthepy.compose.designsystem.HostPlatform

actual fun hostPlatform(): HostPlatform {
    val os = System.getProperty("os.name")?.lowercase().orEmpty()
    return when {
        "mac" in os || "darwin" in os -> HostPlatform.MacOs
        "win" in os -> HostPlatform.Windows
        "linux" in os || "nix" in os || "bsd" in os ->
            linuxDesktop(System.getenv("XDG_CURRENT_DESKTOP"), System.getenv("DESKTOP_SESSION"))
        else -> HostPlatform.Unknown
    }
}
