<#
  Full TV remote for testing on the Android TV / Google TV emulator (or any adb device): every key the app uses,
  from the PC keyboard, sent through adb. Nothing is installed or changed.

  Run (from any PowerShell window):
    powershell -NoProfile -ExecutionPolicy Bypass -File E:\REA\projects\android-app\source\tools\tv-remote.ps1
  Optional: -Serial <device> (default: the first emulator, else the only device).
#>
param([string]$Serial)

$envScript = 'E:\REA\tools\android-env.ps1'
if (Test-Path $envScript) { . $envScript | Out-Null }

if (-not $Serial) {
    $devices = @(adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split "`t")[0] })
    $Serial = ($devices | Where-Object { $_ -like 'emulator-*' } | Select-Object -First 1)
    if (-not $Serial) { $Serial = $devices | Select-Object -First 1 }
}
if (-not $Serial) { Write-Host 'No device found (adb devices is empty).'; exit 1 }

# One adb shell stays open, so each key is sent at once.
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = (Get-Command adb).Source
$psi.Arguments = "-s $Serial shell"
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$shell = [System.Diagnostics.Process]::Start($psi)
$shell.StandardInput.AutoFlush = $true

function Send-Key([string]$code, [switch]$Long) {
    $flag = if ($Long) { '--longpress ' } else { '' }
    $shell.StandardInput.WriteLine("input keyevent $flag$code")
}

$keys = @{
    'UpArrow' = 'KEYCODE_DPAD_UP'; 'DownArrow' = 'KEYCODE_DPAD_DOWN'; 'LeftArrow' = 'KEYCODE_DPAD_LEFT'; 'RightArrow' = 'KEYCODE_DPAD_RIGHT'
    'Enter' = 'KEYCODE_DPAD_CENTER'; 'Backspace' = 'KEYCODE_BACK'; 'Escape' = 'KEYCODE_BACK'
    'PageUp' = 'KEYCODE_CHANNEL_UP'; 'PageDown' = 'KEYCODE_CHANNEL_DOWN'
    'F1' = 'KEYCODE_PROG_RED'; 'F2' = 'KEYCODE_PROG_GREEN'; 'F3' = 'KEYCODE_PROG_YELLOW'; 'F4' = 'KEYCODE_PROG_BLUE'
    'Spacebar' = 'KEYCODE_MEDIA_PLAY_PAUSE'
}
$chars = @{
    'm' = 'KEYCODE_MENU'; 'i' = 'KEYCODE_INFO'; 'g' = 'KEYCODE_GUIDE'; 'h' = 'KEYCODE_HOME'
    's' = 'KEYCODE_MEDIA_STOP'; 'r' = 'KEYCODE_MEDIA_RECORD'; ',' = 'KEYCODE_MEDIA_REWIND'; '.' = 'KEYCODE_MEDIA_FAST_FORWARD'
    '+' = 'KEYCODE_VOLUME_UP'; '=' = 'KEYCODE_VOLUME_UP'; '-' = 'KEYCODE_VOLUME_DOWN'; 'd' = 'KEYCODE_DEL'
}

Write-Host "TV remote for $Serial  (keep this window selected)" -ForegroundColor Cyan
Write-Host @'
  Arrows = D-pad        Enter = OK            L = hold OK (long press)
  Backspace/Esc = Back  H = Home              M = Menu   Shift+M = hold Menu
  0-9 = numbers         PageUp/PageDown = Channel + / -
  I = Info   G = Guide  F1 Red  F2 Green  F3 Yellow  F4 Blue
  Space = Play/Pause    S = Stop   R = Record   , = Rewind   . = Fast forward
  + / - = Volume        D = Delete (backspace in text)        Q = quit
'@

try {
    while ($true) {
        $k = [Console]::ReadKey($true)
        $name = $k.Key.ToString()
        $ch = [string]$k.KeyChar
        if ($ch -eq 'q' -or $ch -eq 'Q') { break }
        if ($ch -eq 'l' -or $ch -eq 'L') { Send-Key 'KEYCODE_DPAD_CENTER' -Long; continue }
        if ($ch -ceq 'M') { Send-Key 'KEYCODE_MENU' -Long; continue }
        if ($ch -match '^[0-9]$') { Send-Key "KEYCODE_$ch"; continue }
        if ($keys.ContainsKey($name)) { Send-Key $keys[$name]; continue }
        if ($chars.ContainsKey($ch.ToLower())) { Send-Key $chars[$ch.ToLower()]; continue }
    }
} finally {
    $shell.StandardInput.WriteLine('exit')
    if (-not $shell.WaitForExit(2000)) { $shell.Kill() }
}
