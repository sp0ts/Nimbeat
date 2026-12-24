# Instala Scream, una tarjeta de sonido virtual, en una máquina de GitHub Actions. Solo para las pruebas: no va en la app.
# Su driver no tiene una firma que Windows acepte, así que se firma aquí con un certificado de usar y tirar.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:RUNNER_TEMP 'scream'
Invoke-WebRequest 'https://github.com/duncanthrax/scream/releases/download/4.0/Scream4.0.zip' -OutFile "$dir.zip"
Expand-Archive "$dir.zip" $dir -Force
$driver = Join-Path $dir 'Install\driver\x64'

$cert = New-SelfSignedCertificate -Type CodeSigningCert -Subject 'CN=Nimbeat CI' -CertStoreLocation Cert:\LocalMachine\My
Export-Certificate -Cert $cert -FilePath "$dir\ci.cer" | Out-Null
Import-Certificate "$dir\ci.cer" -CertStoreLocation Cert:\LocalMachine\Root | Out-Null
Import-Certificate "$dir\ci.cer" -CertStoreLocation Cert:\LocalMachine\TrustedPublisher | Out-Null
$signtool = Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\*\x64\signtool.exe' | Sort-Object FullName | Select-Object -Last 1
& $signtool.FullName sign /sm /s My /sha1 $cert.Thumbprint /fd SHA256 "$driver\Scream.cat"
if ($LASTEXITCODE) { throw 'No se pudo firmar el driver' }

& "$dir\Install\helpers\devcon-x64.exe" install "$driver\Scream.inf" '*Scream'
if ($LASTEXITCODE) { throw "devcon terminó con $LASTEXITCODE" }
Start-Service AudioEndpointBuilder, audiosrv
for ($i = 0; $i -lt 20; $i++) {
    $found = Get-PnpDevice -Class AudioEndpoint -Status OK -ErrorAction SilentlyContinue
    if ($found) { $found | Format-Table FriendlyName, Status; exit 0 }
    Start-Sleep 1
}
throw 'El dispositivo no apareció'
