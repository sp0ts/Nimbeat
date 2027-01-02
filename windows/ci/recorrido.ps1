# Recorre todas las pantallas de la app con la biblioteca de ejemplo y guarda una captura de cada una (Nimbeat/Ui/Tour.cs).
# Después prueba lo que tiene que andar cuando la app no abre: el informe sin ventana. Uso: recorrido.ps1 <Nimbeat.exe> <carpeta>
param([string]$Exe, [string]$Dir)
$ErrorActionPreference = 'Continue'
New-Item -ItemType Directory -Force $Dir | Out-Null
# La pantalla de GitHub es de 1024 × 768 y la ventana mide 1180 × 780: sin esto, Windows la achica.
try { Set-DisplayResolution -Width 1920 -Height 1080 -Force -ErrorAction Stop } catch { Write-Host "::warning::No se pudo agrandar la pantalla: $_" }
$data = Join-Path $env:RUNNER_TEMP 'nimbeat-datos'
$failed = 0

function Abrir([string[]]$Arguments, [int]$Seconds) {
    $p = Start-Process $Exe -ArgumentList $Arguments -PassThru
    $null = $p.Handle   # sin esto, Windows PowerShell no guarda el código de salida
    if (-not $p.WaitForExit($Seconds * 1000)) { $p.Kill(); Write-Host "::error::La app no terminó en $Seconds s: $Arguments"; return -1 }
    return $p.ExitCode
}

$tour = @('--muestra', '--datos', "`"$data`"", '--recorrido', "`"$Dir`"", '--idioma', 'es')
$code = Abrir $tour 240
if (Test-Path "$Dir\recorrido.txt") { Get-Content "$Dir\recorrido.txt" } else { Write-Host '::error::El recorrido no llegó a terminar' }
if ($code) {
    Write-Host "::error::El recorrido terminó con código $code"; $failed++
    Get-Content "$data\cierre.txt", "$data\caida-motor.txt" -ErrorAction SilentlyContinue
    if (-not (Test-Path "$Dir\recorrido.txt")) { & "$PSScriptRoot\depurar.ps1" $Exe $tour }
}

# El informe, sin abrir la ventana. Y que no lleve la ruta ni el nombre de quien usa el PC.
$code = Abrir @('--diagnostico', "`"$Dir`"", '--datos', "`"$data`"") 60
$zip = Get-ChildItem "$Dir\Nimbeat-diagnostico-*.zip" | Select-Object -First 1
if ($code -or -not $zip) { Write-Host "::error::--diagnostico terminó con código $code"; $failed++ }
else {
    $report = Join-Path $env:RUNNER_TEMP 'informe'
    Expand-Archive $zip.FullName $report -Force
    Get-Content "$report\informe.txt"
    '--- registro ---'
    Get-Content "$report\registros\nimbeat.log" | Select-Object -First 60
    $leak = Get-ChildItem $report -Recurse -File | Select-String -SimpleMatch "Users\$env:USERNAME", $env:COMPUTERNAME
    if ($leak) { Write-Host '::error::El informe lleva datos de la persona'; $leak | Select-Object -First 5; $failed++ }
}

# El arranque seguro abre y sigue abierto. Se cierra a la fuerza: la próxima vez la app tiene que decir que se cerró sola.
$p = Start-Process $Exe -ArgumentList '--seguro', '--datos', "`"$data`"" -PassThru
Start-Sleep 5
if ($p.HasExited) { Write-Host '::error::El arranque seguro se cerró'; $failed++ } else { $p.Kill(); $p.WaitForExit() }
$code = Abrir @('--datos', "`"$data`"", '--salida', 'silencio', '--informe', "`"$env:RUNNER_TEMP\otra.txt`"", '--segundos', '3') 60
if (-not (Get-ChildItem "$data\registros\cierre-*.txt" -ErrorAction SilentlyContinue)) { Write-Host '::error::No se dio cuenta de que se había cerrado sola'; $failed++ }
exit $failed
