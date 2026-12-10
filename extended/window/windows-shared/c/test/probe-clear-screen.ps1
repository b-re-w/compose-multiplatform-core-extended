# Probe helper (probe/396-timing-7, not for merging): minimises the runner's own console windows
# (the hosted compute agent's), which on windows-2022 came up over the probe window mid-job (run
# 48244763761), and lists every visible top-level window, so a capture's overlap can be told.
$ErrorActionPreference = 'Stop'
Add-Type @'
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;
public static class ProbeWindows {
    public delegate bool EnumProc(IntPtr window, IntPtr data);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc proc, IntPtr data);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr window);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr window);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr window, StringBuilder text, int count);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr window, out RECT rect);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr window, int command);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr window, out uint process);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    public static List<IntPtr> Visible() {
        var found = new List<IntPtr>();
        EnumWindows((w, d) => { if (IsWindowVisible(w) && !IsIconic(w)) found.Add(w); return true; }, IntPtr.Zero);
        return found;
    }
}
'@
foreach ($window in [ProbeWindows]::Visible()) {
    $text = New-Object System.Text.StringBuilder 512
    [void][ProbeWindows]::GetWindowText($window, $text, 512)
    $title = $text.ToString()
    if ($title -eq '') { continue }
    $rect = New-Object ProbeWindows+RECT
    [void][ProbeWindows]::GetWindowRect($window, [ref]$rect)
    [uint32]$id = 0
    [void][ProbeWindows]::GetWindowThreadProcessId($window, [ref]$id)
    $name = (Get-Process -Id $id -ErrorAction SilentlyContinue).ProcessName
    $minimise = $title -match 'HostedComputeAgent|hosted-compute-agent' -or $name -match 'hosted-compute-agent'
    if ($minimise) { [void][ProbeWindows]::ShowWindow($window, 6) }
    "probe: screen: window '$title' ($name) $($rect.Left),$($rect.Top)-$($rect.Right),$($rect.Bottom)$(if ($minimise) { ', minimised' })"
}
