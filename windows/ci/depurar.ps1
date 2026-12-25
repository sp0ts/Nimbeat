# Repite una apertura que se cerro sola dentro del depurador de Windows y muestra donde fallo.
# Uso: depurar.ps1 <NimbeatLab.exe> <argumentos>
param([string]$Exe, [string[]]$Arguments)
$cdb = 'C:\Program Files (x86)\Windows Kits\10\Debuggers\x64\cdb.exe'
if (-not (Test-Path $cdb)) { Write-Output 'Sin cdb en esta maquina'; exit 0 }
$log = Join-Path $env:TEMP 'cdb.txt'
$p = Start-Process $cdb -ArgumentList (@('-g', '-G', '-logo', $log, '-y', 'srv*C:\simbolos*https://msdl.microsoft.com/download/symbols', '-c', '".exr -1;k 60;!analyze -v;q"', "`"$Exe`"") + $Arguments) -PassThru -WindowStyle Hidden
if (-not $p.WaitForExit(120000)) { $p.Kill() }
Get-Content $log -ErrorAction SilentlyContinue | Where-Object { $_ -notmatch 'ModLoad' } | Select-Object -First 220
