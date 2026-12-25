# Repite las pruebas del motor con sonido y, si alguna se cae, muestra dónde. Un error de memoria o entre hilos solo
# aparece a veces: una sola pasada no lo ve.
# Uso: repetir-motor.ps1 <capi_tests.exe> <carpeta de prueba> <veces> <cambios de salida en cada una> [-Desconectar]
# Con -Desconectar, el dispositivo aparece y desaparece mientras tanto: no abrir es normal, cerrarse sola no.
param([string]$Exe, [string]$Songs, [int]$Times = 10, [int]$Switches = 100, [switch]$Desconectar)
$ErrorActionPreference = 'Continue'   # GitHub lo pone en Stop: un aviso cortaría el diagnóstico
$dumps = Join-Path $env:TEMP 'caidas'
New-Item -ItemType Directory -Force $dumps | Out-Null
$key = 'HKLM:\SOFTWARE\Microsoft\Windows\Windows Error Reporting\LocalDumps\capi_tests.exe'
New-Item -Force $key | Out-Null
Set-ItemProperty $key DumpFolder $dumps
Set-ItemProperty $key DumpType 2 -Type DWord
$options = @("--cambios=$Switches")
if ($Desconectar) {
    $id = (Get-PnpDevice -Class MEDIA -PresentOnly | Where-Object FriendlyName -Match 'Scream' | Select-Object -First 1).InstanceId
    if (-not $id) { Write-Output '::error::No encuentro el dispositivo virtual'; exit 1 }
    $toggle = Start-Job -ArgumentList $id {
        param($id)
        for ($n = 0; ; $n++) {
            Disable-PnpDevice -InstanceId $id -Confirm:$false; Start-Sleep -Milliseconds (150 + $n % 5 * 120)
            Enable-PnpDevice -InstanceId $id -Confirm:$false; Start-Sleep -Milliseconds (500 + $n % 7 * 150)
            "Desconexiones: $($n + 1)"
        }
    }
} else { $options = @('--compartido', '--exclusivo') + $options }
$bad = 0
for ($i = 1; $i -le $Times; $i++) {
    $out = & $Exe $Songs @options
    if ($LASTEXITCODE -lt 0 -or ($LASTEXITCODE -and -not $Desconectar)) {
        $bad++
        "Vuelta ${i}: código $LASTEXITCODE. Lo último que escribió:"
        $out | Select-Object -Last 3 | ForEach-Object { $_.Substring(0, [Math]::Min(160, $_.Length)) }
    } elseif ($Desconectar) { "Vuelta ${i}: $(($out | Select-String 'Cambio \d').Count) aperturas sin dispositivo" }
}
"$bad de $Times vueltas fallaron"
if ($Desconectar) {
    Receive-Job $toggle -ErrorAction SilentlyContinue 2>$null | Select-Object -Last 1
    Stop-Job $toggle
    Enable-PnpDevice -InstanceId $id -Confirm:$false -ErrorAction SilentlyContinue
}
$cdb = 'C:\Program Files (x86)\Windows Kits\10\Debuggers\x64\cdb.exe'
if ($bad -and (Test-Path $cdb)) {
    Get-ChildItem $dumps -Filter *.dmp | Select-Object -First 3 | ForEach-Object {
        "::group::$($_.Name)"
        & $cdb -z $_.FullName -y 'srv*C:\simbolos*https://msdl.microsoft.com/download/symbols' -c '.ecxr;k 40;lm;~*k 12;q' | Select-Object -Last 260
        '::endgroup::'
    }
}
exit [int]($bad -gt 0)
