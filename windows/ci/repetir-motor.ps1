# Repite las pruebas del motor con sonido. Un error de memoria o entre hilos solo aparece a veces: una pasada no lo ve.
# Si alguna vuelta se cae, capi_tests dice en qué función.
# Uso: repetir-motor.ps1 <capi_tests.exe> <carpeta de prueba> <veces> <cambios de salida en cada una> [-Desconectar]
# Con -Desconectar, el dispositivo aparece y desaparece mientras tanto: no abrir es normal, cerrarse sola no.
param([string]$Exe, [string]$Songs, [int]$Times = 10, [int]$Switches = 100, [switch]$Desconectar)
$ErrorActionPreference = 'Continue'   # GitHub lo pone en Stop: un aviso cortaría el diagnóstico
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
    $out = & $Exe $Songs @options 2>$null
    if ($LASTEXITCODE -lt 0 -or ($LASTEXITCODE -and -not $Desconectar)) {
        $bad++
        "Vuelta ${i}: código $LASTEXITCODE. Lo último que escribió:"
        $crash = $out | Select-String 'SE CAY' | Select-Object -First 1
        $(if ($crash) { $out | Select-Object -Skip ($crash.LineNumber - 2) } else { $out | Select-Object -Last 5 }) |
            ForEach-Object { $_.Substring(0, [Math]::Min(200, $_.Length)) }
    } elseif ($Desconectar) { "Vuelta ${i}: $(($out | Select-String 'Cambio \d').Count) aperturas sin dispositivo" }
}
"$bad de $Times vueltas fallaron"
if ($Desconectar) {
    Receive-Job $toggle -ErrorAction SilentlyContinue 2>$null | Select-Object -Last 1
    Stop-Job $toggle
    Enable-PnpDevice -InstanceId $id -Confirm:$false -ErrorAction SilentlyContinue
}
exit [int]($bad -gt 0)
