# Repite las pruebas del motor con sonido y, si alguna se cae, muestra dónde. Un error de memoria o entre hilos solo
# aparece a veces: una sola pasada no lo ve.
# Uso: repetir-motor.ps1 <capi_tests.exe> <carpeta de prueba> <veces> <cambios de salida en cada una>
param([string]$Exe, [string]$Songs, [int]$Times = 10, [int]$Switches = 100)
$dumps = Join-Path $env:TEMP 'caidas'
New-Item -ItemType Directory -Force $dumps | Out-Null
$key = 'HKLM:\SOFTWARE\Microsoft\Windows\Windows Error Reporting\LocalDumps\capi_tests.exe'
New-Item -Force $key | Out-Null
Set-ItemProperty $key DumpFolder $dumps
Set-ItemProperty $key DumpType 2 -Type DWord
$bad = 0
for ($i = 1; $i -le $Times; $i++) {
    $out = & $Exe $Songs --compartido --exclusivo "--cambios=$Switches"
    if ($LASTEXITCODE) {
        $bad++
        "Vuelta ${i}: código $LASTEXITCODE. Lo último que escribió:"
        $out | Select-Object -Last 3 | ForEach-Object { $_.Substring(0, [Math]::Min(160, $_.Length)) }
    }
}
"$bad de $Times vueltas fallaron"
$cdb = 'C:\Program Files (x86)\Windows Kits\10\Debuggers\x64\cdb.exe'
if ($bad -and (Test-Path $cdb)) {
    Get-ChildItem $dumps -Filter *.dmp | Select-Object -First 3 | ForEach-Object {
        "::group::$($_.Name)"
        & $cdb -z $_.FullName -y 'srv*C:\simbolos*https://msdl.microsoft.com/download/symbols' -c '.ecxr;k 40;lm;~*k 12;q' | Select-Object -Last 260
        '::endgroup::'
    }
}
exit [int]($bad -gt 0)
