namespace Nimbeat.Texts;

// Lo que no está en la maqueta ni en Android.
public static partial class Tx
{
    // abrir
    public static string open_folder => T("Abrir una carpeta", "Open a folder");
    public static string nothing_to_play => T("No hay canciones que Nimbeat pueda reproducir ahí.", "There are no songs there that Nimbeat can play.");
    public static string output_gone(object? a) => F("Se desconectó {0}.", "{0} was disconnected.", a);
    public static string action_failed => T("No se pudo hacer", "That didn't work");
    public static string page_failed => T("Esta pantalla no se pudo mostrar", "This screen couldn't be shown");
    public static string start_note => T("Elige por dónde empezar.", "Pick where to start.");
    public static string album_gone => T("Este álbum ya no está en tu biblioteca", "This album is no longer in your library");
    public static string album_gone_body => T("Sus archivos se quitaron o cambiaron de álbum.", "Its files were removed or moved to another album.");
    public static string playlist_gone => T("Esta playlist ya no existe", "This playlist no longer exists");
    public static string language_system => T("El de Windows", "Same as Windows");

    // diagnóstico y cierres
    public static string crash_title => T("Nimbeat se cerró solo la última vez", "Nimbeat closed by itself last time");
    public static string crash_body => T("Quedó guardado qué pasó. Con ese informe se puede encontrar la causa.", "What happened was saved. That report helps find the cause.");
    public static string crash_see => T("Ver diagnóstico", "See diagnostics");
    public static string crash_last => T("Último cierre inesperado", "Last unexpected close");
    public static string safe_title => T("Arranque seguro", "Safe start");
    public static string safe_body => T("Sin fuentes ni salida de audio. Cierra y abre Nimbeat para volver a lo normal.", "No sources and no audio output. Close and reopen Nimbeat to go back to normal.");
    public static string error_code(object? a) => F("Código {0}", "Code {0}", a);
    public static string report_saved_in(object? a) => F("Informe guardado en {0}", "Report saved in {0}", a);
    public static string report_failed(object? a) => F("No se pudo guardar el informe. Código {0}", "Couldn't save the report. Code {0}", a);
    public static string library_failed => T("No se pudo abrir la biblioteca.", "Couldn't open the library.");
    public static string data_reset => T("La biblioteca estaba dañada: se guardó aparte y se empezó otra. Tus archivos no se tocaron.", "The library was damaged: it was set aside and a new one was started. Your files weren't touched.");
}
