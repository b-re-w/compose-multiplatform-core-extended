package org.thisisthepy.compose.adaptive

import org.thisisthepy.compose.designsystem.DesignSystemId
import org.thisisthepy.compose.designsystem.HostPlatform

/** The platform this build is running on, and on Linux the desktop the session belongs to. */
expect fun hostPlatform(): HostPlatform

/**
 * The design system an application gets on [platform] when it did not choose one.
 *
 * Linux outside GNOME and KDE takes Deepin, and a platform nobody recognised takes Material 3,
 * the one system that is drawn by its own vendor's library everywhere.
 */
fun platformDefaultDesignSystemId(platform: HostPlatform = hostPlatform()): DesignSystemId =
    when (platform) {
        HostPlatform.Android, HostPlatform.Unknown -> DesignSystemId.Material3
        HostPlatform.MacOs, HostPlatform.Ios -> DesignSystemId.LiquidGlass
        HostPlatform.Windows, HostPlatform.Web -> DesignSystemId.Fluent
        HostPlatform.LinuxGnome -> DesignSystemId.Gnome
        HostPlatform.LinuxKde -> DesignSystemId.Breeze
        HostPlatform.LinuxOther -> DesignSystemId.Deepin
    }

/**
 * Which desktop a Linux session belongs to, from `XDG_CURRENT_DESKTOP` and, where that is
 * empty, `DESKTOP_SESSION`. The first is a list on some distributions ("ubuntu:GNOME"), so
 * the name is looked for inside it.
 */
internal fun linuxDesktop(xdgCurrentDesktop: String?, desktopSession: String?): HostPlatform {
    val value = xdgCurrentDesktop?.takeIf { it.isNotBlank() } ?: desktopSession.orEmpty()
    return when {
        value.contains("GNOME", ignoreCase = true) -> HostPlatform.LinuxGnome
        value.contains("KDE", ignoreCase = true) -> HostPlatform.LinuxKde
        else -> HostPlatform.LinuxOther
    }
}
