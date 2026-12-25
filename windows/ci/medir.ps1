# Abre la app con canciones, recorre la lista, y muestra el informe. Uso: medir.ps1 <NimbeatLab.exe> <canciones> <salida> <informe>
param([string]$Exe, [string]$Songs, [string]$Output, [string]$Report)
$log = Join-Path $env:TEMP 'nimbeat-lab-error.txt'
Remove-Item $log, $Report -ErrorAction SilentlyContinue
$p = Start-Process $Exe -ArgumentList "`"$Songs`"", '--salida', $Output, '--desplazar', '--segundos', '3', '--informe', "`"$Report`"" -PassThru
if (-not $p.WaitForExit(90000)) { $p.Kill(); Write-Output '::error::La app no terminó la medición' }
if (Test-Path $log) { Get-Content $log }
if (-not (Test-Path $Report)) { Write-Output "::error::No hay informe (código $($p.ExitCode))"; exit 1 }
Get-Content $Report
if ((Get-Content $Report -Raw) -match 'Error:') { exit 1 }
