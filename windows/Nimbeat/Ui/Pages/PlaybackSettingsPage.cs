using Nimbeat.Navigation;
using Nimbeat.Settings;
using Nimbeat.Texts;

namespace Nimbeat.Ui;

/// <summary>Ajustes › Reproducción (<c>ajustes-reproduccion</c>). «Durante una llamada» llega con la integración con Windows (paso P13).</summary>
internal sealed partial class PlaybackSettingsPage : SettingsPage
{
    public PlaybackSettingsPage(Hub hub, Place place) : base(hub, place, "ajustes-reproduccion")
    {
        var set = hub.Settings;
        Show(Tx.settings_playback, Tx.settings_playback_sub, null, null,
            Follow(() => $"{set.Copy.Value}", () => Group(Tx.pb_songs,
                Rows.Row(S, Tx.pb_gapless, Tx.pb_gapless_note, Controls.Tag(S, Tx.always, "ok"), info: Tx.pb_gapless_body),
                Rows.Pick(S, Tx.pb_copy, Tx.pb_copy_note, [("best", Tx.c_copy_best, ""), ("device", Tx.c_copy_device, "")], () => set.Copy.Value == CopyChoice.Best ? "best" : "device", v => set.Copy.Value = v == "best" ? CopyChoice.Best : CopyChoice.Device, info: Tx.pb_copy_body))),
            Follow(() => $"{set.ReplayGain.Value}|{set.UntaggedDb.Value}|{set.PreventClipping.Value}", () => Group("ReplayGain", ReplayGain(hub),
                Rows.Pick(S, Tx.pb_untagged, Tx.pb_untagged_note, [("0", Tx.c_untagged_0, ""), ("3", Tx.c_untagged_3, ""), ("6", Tx.c_untagged_6, ""), ("9", Tx.c_untagged_9, "")], () => set.UntaggedDb.Value.ToString(), v => set.UntaggedDb.Value = int.Parse(v)),
                Rows.Switch(S, Tx.pb_clip, Tx.pb_clip_note, set.PreventClipping.Value, on => set.PreventClipping.Value = on))),
            Follow(() => $"{set.PauseOnDisconnect.Value}|{set.LongPauseMinutes.Value}", () => Group(Tx.pb_pauses,
                Rows.Switch(S, Tx.pb_unplug, Tx.pb_unplug_note, set.PauseOnDisconnect.Value, on => set.PauseOnDisconnect.Value = on),
                Rows.Pick(S, Tx.pb_long, Tx.pb_long_note, [("5", Tx.c_longpause_5, ""), ("15", Tx.c_longpause_15, ""), ("30", Tx.c_longpause_30, ""), ("0", Tx.c_longpause_never, "")], () => set.LongPauseMinutes.Value.ToString(), v => set.LongPauseMinutes.Value = int.Parse(v), info: Tx.pb_long_body))),
            Foot(Tx.np_resume_note));
    }

    /// <summary>ReplayGain está aquí y en Sonido y salidas.</summary>
    public static Microsoft.UI.Xaml.Controls.Grid ReplayGain(Hub hub) => Rows.Pick(S, "ReplayGain", Tx.rg_note,
        [("Off", Tx.c_rg_off, Tx.c_rg_off_note), ("Track", Tx.c_rg_track, Tx.c_rg_track_note), ("Album", Tx.c_rg_album, Tx.c_rg_album_note), ("Auto", Tx.c_rg_auto, Tx.c_rg_auto_note)],
        () => hub.Settings.ReplayGain.Value.ToString(), v => hub.Settings.ReplayGain.Value = v switch { "Track" => ReplayGainMode.Track, "Album" => ReplayGainMode.Album, "Auto" => ReplayGainMode.Auto, _ => ReplayGainMode.Off }, info: Tx.rg_body);
}
