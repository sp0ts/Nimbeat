# Abre la app con canciones, recorre la lista, y muestra el informe. Uso: medir.ps1 <Nimbeat.exe> <canciones> <salida> <informe>
param([string]$Exe, [string]$Songs, [string]$Output, [string]$Report)
$data = Join-Path $env:RUNNER_TEMP 'nimbeat-medir'
$log = Join-Path $data 'registros\nimbeat.log'
Remove-Item $Report -ErrorAction SilentlyContinue
$p = Start-Process $Exe -ArgumentList "`"$Songs`"", '--salida', $Output, '--desplazar', '--segundos', '3', '--informe', "`"$Report`"", '--datos', "`"$data`"" -PassThru
if (-not $p.WaitForExit(90000)) { $p.Kill(); Write-Output '::error::La app no terminó la medición' }
Get-Content $log, "$data\cierre.txt", "$data\caida-motor.txt" -ErrorAction SilentlyContinue
if (-not (Test-Path $Report)) { Write-Output "::error::No hay informe (código $($p.ExitCode))"; exit 1 }
Get-Content $Report
if ((Get-Content $Report -Raw) -match 'Error:') { exit 1 }
