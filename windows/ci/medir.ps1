# Abre la app con canciones, recorre la lista, comprueba que suenan de verdad por esa salida y muestra el informe; después, lo mismo en compartido.
# Uso: medir.ps1 <Nimbeat.exe> <canciones> <exclusivo|silencio> <informe>
param([string]$Exe, [string]$Songs, [string]$Output, [string]$Report)
$data = Join-Path $env:RUNNER_TEMP 'nimbeat-medir'
$log = Join-Path $data 'registros\nimbeat.log'
$bad = 0

function Medir([string]$Output, [string]$File, [string[]]$More) {
    Remove-Item $File -ErrorAction SilentlyContinue
    $p = Start-Process $Exe -ArgumentList (@("`"$Songs`"", '--salida', $Output, '--informe', "`"$File`"", '--datos', "`"$data`"") + $More) -PassThru
    if (-not $p.WaitForExit(90000)) { $p.Kill(); Write-Host '::error::La app no terminó la medición' }
    if (-not (Test-Path $File)) { Write-Host "::error::No hay informe (código $($p.ExitCode))"; $script:bad++; return }
    $text = Get-Content $File -Raw
    Write-Host "===== $Output`n$text"
    if ($text -match 'Error:') { Write-Host '::error::El reproductor avisó de un problema'; $script:bad++ }
    $kind = @{ exclusivo = 'exclusive'; compartido = 'shared' }[$Output]
    if ($kind -and $text -notmatch "Sonó por $kind") { Write-Host "::error::No sonó nada en $Output"; $script:bad++ }
}

Medir $Output $Report @('--desplazar', '--segundos', '3')
if ($Output -eq 'exclusivo') { Medir 'compartido' "$Report.compartido.txt" @('--segundos', '6') }
Get-Content $log, "$data\cierre.txt", "$data\caida-motor.txt" -ErrorAction SilentlyContinue
exit $bad
