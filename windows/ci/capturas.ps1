# Abre la app en cada pantalla y tema, y guarda la imagen de la ventana. Corre en Windows PowerShell 5.1. Uso: capturas.ps1 <NimbeatLab.exe> <carpeta>
param([string]$Exe, [string]$Dir)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force $Dir | Out-Null
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System; using System.Drawing; using System.Runtime.InteropServices;
public static class Shot {
  [StructLayout(LayoutKind.Sequential)] struct R { public int L, T, Rt, B; }
  [DllImport("user32")] static extern bool GetWindowRect(IntPtr w, out R r);
  [DllImport("user32")] static extern bool PrintWindow(IntPtr w, IntPtr dc, uint flags);
  public static void Save(IntPtr w, string path) {
    R r; GetWindowRect(w, out r);
    using (Bitmap b = new Bitmap(r.Rt - r.L, r.B - r.T)) {
      using (Graphics g = Graphics.FromImage(b)) { IntPtr dc = g.GetHdc(); PrintWindow(w, dc, 2); g.ReleaseHdc(dc); }   // 2: tambien lo que dibuja la GPU
      b.Save(path, System.Drawing.Imaging.ImageFormat.Png);
    }
  }
}
'@
$failed = 0
foreach ($theme in 'claro', 'oscuro') {
    foreach ($screen in 'reproduciendo', 'cola', 'ruta', 'sonido', 'lista') {
        $p = Start-Process $Exe -ArgumentList '--muestra', '--tema', $theme, '--pantalla', $screen, '--salida', 'silencio' -PassThru
        Start-Sleep -Seconds $(if ($screen -eq 'lista') { 9 } else { 4 })
        $p.Refresh()
        if ($p.HasExited -or $p.MainWindowHandle -eq 0) {
            Write-Output "::error::$screen ($theme): la app no abrió su ventana"; $failed++
            if ($failed -eq 1) { & "$PSScriptRoot\depurar.ps1" $Exe @('--muestra', '--tema', $theme, '--pantalla', $screen, '--salida', 'silencio') }
            continue
        }
        [Shot]::Save($p.MainWindowHandle, (Join-Path $Dir "$theme-$screen.png"))
        $p.Kill()
        $p.WaitForExit()
    }
}
$log = Join-Path $env:TEMP 'nimbeat-lab-error.txt'
if (Test-Path $log) { Get-Content $log; $failed++ }
exit $failed
