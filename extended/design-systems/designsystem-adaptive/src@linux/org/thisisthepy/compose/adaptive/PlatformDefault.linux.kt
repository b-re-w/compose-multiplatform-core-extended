package org.thisisthepy.compose.adaptive

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import org.thisisthepy.compose.designsystem.HostPlatform
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class)
actual fun hostPlatform(): HostPlatform =
    linuxDesktop(getenv("XDG_CURRENT_DESKTOP")?.toKString(), getenv("DESKTOP_SESSION")?.toKString())
