namespace Nimbeat.Texts;

// Lo que no está en la maqueta ni en Android.
public static partial class Tx
{
    // abrir
    public static string see => T("Ver", "See");
    public static string open_folder => T("Abrir una carpeta", "Open a folder");
    public static string nothing_to_play => T("No hay canciones que Nimbeat pueda reproducir ahí.", "There are no songs there that Nimbeat can play.");
    public static string action_failed => T("No se pudo hacer", "That didn't work");
    public static string page_failed => T("Esta pantalla no se pudo mostrar", "This screen couldn't be shown");
    public static string start_note => T("Elige por dónde empezar.", "Pick where to start.");
    public static string album_gone => T("Este álbum ya no está en tu biblioteca", "This album is no longer in your library");
    public static string album_gone_body => T("Sus archivos se quitaron o cambiaron de álbum.", "Its files were removed or moved to another album.");
    public static string playlist_gone => T("Esta playlist ya no existe", "This playlist no longer exists");
    public static string language_system => T("El de Windows", "Same as Windows");

    // salidas
    public static string out_hdmi => T("HDMI o DisplayPort", "HDMI or DisplayPort");
    public static string out_digital => T("Salida digital", "Digital output");
    public static string out_none => T("Este PC no tiene ninguna salida de audio conectada. Conecta una y toca Reproducir.", "This PC has no audio output connected. Connect one and press Play.");
    public static string out_busy => T("Otra app está usando esa salida en exclusivo. Ciérrala y toca Reproducir, o elige Compartido.", "Another app is using that output in exclusive mode. Close it and press Play, or choose Shared.");
    public static string out_forbidden => T("Windows no permite el modo exclusivo en esa salida. Se activa en sus propiedades, en Sonido; o elige Compartido.", "Windows doesn't allow exclusive mode on that output. Turn it on in its properties, under Sound; or choose Shared.");
    public static string out_format => T("Esa salida no acepta el formato de esta canción en exclusivo. Elige Compartido.", "That output doesn't accept this song's format in exclusive mode. Choose Shared.");
    public static string out_timeout => T("La salida no respondió. La canción quedó en pausa en ese punto: desconecta y vuelve a conectar el equipo, y toca Reproducir.", "The output didn't respond. The song is paused right there: unplug and reconnect the device, then press Play.");
    public static string out_cancelled => T("Se dejó de abrir la salida.", "Opening the output was cancelled.");
    public static string out_failed => T("No se pudo usar la salida de audio. La canción quedó en pausa en ese punto.", "Couldn't use the audio output. The song is paused right there.");
    public static string out_auto_shared(object? a) => F("Suena en Compartido. {0}", "Playing in Shared. {0}", a);
    public static string vol_hardware(object? a) => F("Mueve el volumen de {0}: Nimbeat no toca la señal.", "Moves {0}'s own volume: Nimbeat doesn't touch the signal.", a);
    public static string volmode_auto_own => T("En el volumen propio del DAC: Nimbeat lo mueve ahí y no toca la señal, tampoco la del DSD.", "On the DAC's own volume: Nimbeat moves it there and doesn't touch the signal, DSD included.");
    public static string volmode_auto_unknown => T("En el volumen propio del DAC, si lo tiene. Si no, digital con dither: al 100 % la señal pasa intacta y el DSD queda a volumen fijo.", "On the DAC's own volume, if it has one. If not, digital with dither: at 100% the signal passes untouched and DSD stays at fixed volume.");
    public static string volmode_dac_own => T("Siempre en el volumen propio del DAC: Nimbeat nunca toca la señal.", "Always on the DAC's own volume: Nimbeat never touches the signal.");
    public static string volmode_dac_unknown => T("Nimbeat nunca toca la señal: el volumen es el propio del DAC o, si no tiene, su perilla.", "Nimbeat never touches the signal: volume is the DAC's own or, if it has none, its knob.");
    public static string mode_shared_unknown => T("La música suena junto con las demás apps, en el mezclador de Windows, que trabaja a una sola frecuencia. No es bit-perfect.", "Music plays along with other apps, in the Windows mixer, which works at a single rate. It's not bit-perfect.");
    public static string out_gone => T("Esa salida ya no está.", "That output is gone.");
    public static string out_windows => T("La de Windows", "Same as Windows");
    public static string out_windows_now(object? a) => F("Ahora, {0}", "Right now, {0}", a);
    public static string out_first => T("Cuál se usa", "Which one is used");
    public static string dac_ask_failed => T("No se pudo preguntar: otra app lo está usando", "Couldn't ask: another app is using it");
    public static string dac_bits_to(object? a, object? b) => F("{0} bit hasta {1}", "{0} bit up to {1}", a, b);
    public static string dac_no_dop => T("No le cabe: el DSD se convierte a PCM", "It doesn't fit: DSD is converted to PCM");
    public static string vol_loud_title => T("Sonaría al máximo", "It would play at full volume");
    public static string vol_loud_yes => T("Sonar al máximo", "Play at full volume");
    public static string vol_loud_soft => T("Usar volumen por software", "Use software volume");
    public static string vol_loud_auto => T("Usar Automático", "Use Automatic");

    // apariencia
    public static string motion => T("Movimiento", "Motion");
    public static string motion_note => T("El de Windows › Accesibilidad › Efectos visuales", "From Windows › Accessibility › Visual effects");
    public static string look_lists => T("Listas y ventana", "Lists and window");
    public static string ui_dense_note => T("Más canciones a la vista en las tablas", "More songs in view in the tables");
    public static string ui_status_note => T("Abajo: las fuentes, lo elegido y la ruta de señal", "At the bottom: sources, what's selected and the signal path");

    // ecualizador
    public static string eq_export => T("Exportar a un archivo", "Export to a file");
    public static string eq_export_note => T("En el formato de Equalizer APO", "In the Equalizer APO format");
    public static string eq_exported(object? a) => F("Guardado en {0}", "Saved in {0}", a);
    public static string eq_name_taken => T("Ya hay un preset con ese nombre.", "There's already a preset with that name.");
    public static string eq_save_failed(object? a) => F("No se pudo guardar el archivo. Código {0}", "Couldn't save the file. Code {0}", a);
    public static string autoeq_start => T("Escribe el modelo y elige el tuyo: su corrección queda como preset.", "Type the model and pick yours: its correction becomes a preset.");
    public static string queue_save => T("Guardar como playlist", "Save as playlist");

    // por qué no suena una canción
    public static string pl_file_missing => T("el archivo ya no está en su carpeta", "the file is no longer in its folder");
    public static string pl_file_unreadable => T("el archivo está dañado o no es de un formato que Nimbeat conozca", "the file is damaged or isn't in a format Nimbeat knows");
    public static string pl_couldnt_open_song => T("No se pudo abrir la canción.", "Couldn't open the song.");

    // ruta de señal: lo que la maqueta no dice porque no pasa en sus ejemplos
    public static string proc_bits(object? a) => F("A {0} bits", "To {0} bits", a);
    public static string path_proc_bits(object? a, object? b) => F("La salida no ofrece {0} bits a esa frecuencia: se redondea a {1} con dither", "The output doesn't offer {0} bits at that rate: it's rounded to {1} with dither", a, b);
    public static string path_proc_round(object? a) => F("El archivo se decodifica en float: se redondea a los {0} bits que recibe la salida, con dither", "The file decodes in float: it's rounded to the {0} bits the output takes, with dither", a);
    public static string path_proc_rg_zero => T("ReplayGain está encendido y a esta canción no le cambia nada", "ReplayGain is on and changes nothing in this song");
    public static string path_vol_hardware(object? a) => F("En el DAC, al {0} %", "On the DAC, at {0}%", a);
    public static string path_vol_muted => T("En silencio", "Muted");
    public static string path_vol_muted_note => T("La música sigue corriendo y no se oye", "The music keeps going and isn't heard");
    public static string path_src_download => T("Descargada en este PC", "Downloaded to this PC");

    // fuentes de este PC
    public static string src_away => T("No responde o no hay conexión. Lo que ya se leyó sigue en tu biblioteca.", "It isn't responding or there's no connection. What was already read stays in your library.");
    public static string src_away_pc => T("La carpeta no está: se movió, se borró o su disco no está conectado. Nada se quita de tu biblioteca; al volver, se pone al día sola.", "The folder isn't there: it was moved, deleted or its drive isn't connected. Nothing leaves your library; when it's back, it updates by itself.");
    public static string src_denied => T("Windows no deja leer esta carpeta. Revisa sus permisos.", "Windows won't let this folder be read. Check its permissions.");
    public static string src_empty_now => T("La carpeta está vacía y antes tenía música. Nada se quita de tu biblioteca; si la vaciaste tú, toca Actualizar ahora.", "The folder is empty and used to have music. Nothing leaves your library; if you emptied it, press Update now.");
    public static string src_failed => T("No se pudo leer esta fuente. Se vuelve a intentar sola.", "This source couldn't be read. It will be tried again by itself.");
    public static string src_away_short => T("no está", "not there");
    public static string src_away_state => T("La carpeta no está", "The folder isn't there");
    public static string src_denied_state => T("Sin permiso para leerla", "No permission to read it");
    public static string src_empty_state => T("Ahora está vacía", "It's empty now");
    public static string src_failed_state => T("No se pudo leer", "Couldn't be read");
    public static string src_updated(object? a) => F("Actualizada {0}", "Updated {0}", a);
    public static string src_never => T("Sin leer todavía", "Not read yet");
    public static string src_finding => T("Buscando música…", "Looking for music…");
    public static string src_other_folder => T("Esa carpeta es parte de otra de tus fuentes.", "That folder is part of another of your sources.");
    public static string src_open_folder(object? a) => F("Entrar en {0}", "Open {0}", a);
    public static string src_no_subfolders => T("No tiene subcarpetas.", "It has no subfolders.");
    public static string src_counting => T("Contando canciones…", "Counting songs…");
    public static string src_no_songs_here => T("Aquí no hay canciones que Nimbeat pueda reproducir.", "There are no songs here that Nimbeat can play.");
    public static string src_gone => T("Esta fuente ya no está en tu biblioteca", "This source is no longer in your library");
    public static string src_this_pc => T("Este PC", "This PC");
    public static string src_failed_short => T("con error", "error");
    public static string src_looking(object? a) => F("Buscando música: {0}", "Looking for music: {0}", a);
    public static string src_waiting => T("En espera", "Waiting");
    public static string src_cancelled => T("Cancelado. Lo leído queda guardado.", "Cancelled. What was read is saved.");
    public static string src_added_x(object? a) => F("{0} agregada. Su música va apareciendo mientras se lee.", "{0} added. Its music shows up as it's read.", a);
    public static string src_already(object? a) => F("Esa carpeta ya está en tu biblioteca, en {0}", "That folder is already in your library, in {0}", a);
    public static string src_not_folder => T("Suelta una carpeta, o un archivo que esté en ella.", "Drop a folder, or a file that's in it.");
    public static string src_no_folder => T("No se pudo abrir esa carpeta.", "Couldn't open that folder.");
    public static string src_done_new(object? a) => F("{0} nuevas", "{0} new", a);
    public static string src_unread(object? a) => F("{0} archivos no se pudieron leer. Se vuelve a intentar la próxima vez.", "{0} files couldn't be read. They'll be tried again next time.", a);
    public static string pick_folder => T("Elegir otra carpeta…", "Pick another folder…");
    public static string cancel_reading => T("Dejar de leer", "Stop reading");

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
