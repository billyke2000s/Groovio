using System.Text;
using System.Text.Json;
using Windows.Media;
using Windows.Media.Playback;

Console.InputEncoding = Encoding.UTF8;
Console.OutputEncoding = new UTF8Encoding(false);
if (args.Contains("--smoke-test")) { Console.WriteLine("Groovio media session helper"); return; }
using var player = new MediaPlayer();
player.CommandManager.IsEnabled = false;
var controls = player.SystemMediaTransportControls;
controls.IsEnabled = false;
controls.IsPlayEnabled = true;
controls.IsPauseEnabled = true;
controls.IsNextEnabled = true;
controls.IsPreviousEnabled = true;
controls.IsStopEnabled = true;
var gate = new object();
void Send(string message) { lock (gate) { Console.WriteLine(message); Console.Out.Flush(); } }
controls.ButtonPressed += (_, e) => {
    var command = e.Button switch {
        SystemMediaTransportControlsButton.Play => "play",
        SystemMediaTransportControlsButton.Pause => "pause",
        SystemMediaTransportControlsButton.Next => "next",
        SystemMediaTransportControlsButton.Previous => "previous",
        SystemMediaTransportControlsButton.Stop => "stop",
        _ => ""
    };
    if (command.Length > 0) Send(command);
};
controls.PlaybackPositionChangeRequested += (_, e) => Send("seek:" + (long)e.RequestedPlaybackPosition.TotalMilliseconds);
string? lastTitle = null, lastArtist = null;
while (Console.ReadLine() is { } line) {
    if (line.Length > 16384) continue;
    try {
        using var doc = JsonDocument.Parse(line);
        var data = doc.RootElement;
        var title = data.GetProperty("title").GetString() ?? "";
        var artist = data.GetProperty("artist").GetString() ?? "";
        var state = data.GetProperty("state").GetString() ?? "";
        controls.IsEnabled = state != "closed";
        controls.PlaybackStatus = state switch {
            "playing" => MediaPlaybackStatus.Playing,
            "paused" => MediaPlaybackStatus.Paused,
            _ => MediaPlaybackStatus.Closed
        };
        if (lastTitle != title || lastArtist != artist) {
            var display = controls.DisplayUpdater;
            display.Type = MediaPlaybackType.Music;
            display.MusicProperties.Title = title;
            display.MusicProperties.Artist = artist;
            display.Update();
            lastTitle = title; lastArtist = artist;
        }
        var duration = Math.Max(0, data.GetProperty("duration").GetInt64());
        var position = Math.Clamp(data.GetProperty("position").GetInt64(), 0, duration);
        if (duration > 0) {
            controls.UpdateTimelineProperties(new SystemMediaTransportControlsTimelineProperties {
                StartTime = TimeSpan.Zero, EndTime = TimeSpan.FromMilliseconds(duration),
                MinSeekTime = TimeSpan.Zero, MaxSeekTime = TimeSpan.FromMilliseconds(duration),
                Position = TimeSpan.FromMilliseconds(position)
            });
        }
    } catch (Exception e) { Console.Error.WriteLine(e.Message); }
}
controls.IsEnabled = false;
