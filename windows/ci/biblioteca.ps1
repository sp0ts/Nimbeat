# La biblioteca con música de verdad: agrega una carpeta, la escanea, ve sus canciones, reproduce, cambia archivos con la app abierta, la desconecta y mide diez mil
# (Nimbeat/Ui/TourLibrary.cs). Uso: biblioteca.ps1 <Nimbeat.exe> <carpeta con un archivo de cada formato> <compartido|silencio> <carpeta de salida>
param([string]$Exe, [string]$Songs, [string]$Output, [string]$Dir)
$data = Join-Path $env:RUNNER_TEMP 'nimbeat-biblioteca'
New-Item -ItemType Directory -Force $Dir | Out-Null
$p = Start-Process $Exe -ArgumentList '--biblioteca', "`"$Songs`"", '--recorrido', "`"$Dir`"", '--datos', "`"$data`"", '--salida', $Output, '--idioma', 'es' -PassThru
$null = $p.Handle
$bad = 0
if (-not $p.WaitForExit(480000)) { $p.Kill(); Write-Host '::error::El recorrido de la biblioteca no terminó'; $bad = 1 }
if (Test-Path "$Dir\biblioteca.txt") { Get-Content "$Dir\biblioteca.txt" } else { Write-Host '::error::El recorrido de la biblioteca no dejó resultados'; $bad = 1 }
if ($p.ExitCode) { Write-Host "::error::La biblioteca terminó con código $($p.ExitCode)"; $bad = 1 }
Get-Content "$data\registros\nimbeat.log", "$data\cierre.txt", "$data\caida-motor.txt" -ErrorAction SilentlyContinue | Select-Object -First 200
exit $bad
