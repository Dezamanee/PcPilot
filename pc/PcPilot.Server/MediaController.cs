using Windows.Media.Control;

namespace PcPilot.Server;

internal sealed class MediaPlaybackState
{
    public bool Available { get; set; }
    public string Status { get; set; } = "none";
    public string Title { get; set; } = "";
    public string Artist { get; set; } = "";
    public string Source { get; set; } = "";
    public long PositionMs { get; set; }
    public long DurationMs { get; set; }
}

internal sealed class MediaController
{
    private readonly object _lock = new();
    private (DateTime At, MediaPlaybackState State)? _cache;

    public async Task<MediaPlaybackState> GetAsync()
    {
        lock (_lock)
        {
            if (_cache.HasValue && (DateTime.UtcNow - _cache.Value.At).TotalMilliseconds < 600)
                return _cache.Value.State;
        }
        MediaPlaybackState state;
        try
        {
            var manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
            var session = manager?.GetCurrentSession();
            if (session == null)
            {
                state = new MediaPlaybackState { Available = true, Status = "none" };
            }
            else
            {
                var info = session.GetPlaybackInfo();
                string status = info.PlaybackStatus switch
                {
                    GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing => "playing",
                    GlobalSystemMediaTransportControlsSessionPlaybackStatus.Paused => "paused",
                    GlobalSystemMediaTransportControlsSessionPlaybackStatus.Stopped => "stopped",
                    GlobalSystemMediaTransportControlsSessionPlaybackStatus.Changing => "playing",
                    _ => "none"
                };
                string title = "", artist = "", source = "";
                try
                {
                    var props = await session.TryGetMediaPropertiesAsync();
                    if (props != null)
                    {
                        title = props.Title ?? "";
                        artist = props.Artist ?? "";
                    }
                }
                catch
                {
                }
                try
                {
                    source = session.SourceAppUserModelId ?? "";
                }
                catch
                {
                }
                long pos = 0, dur = 0;
                try
                {
                    var tl = session.GetTimelineProperties();
                    pos = (long)Math.Max(0, tl.Position.TotalMilliseconds);
                    dur = (long)Math.Max(0, tl.EndTime.TotalMilliseconds);
                }
                catch
                {
                }
                state = new MediaPlaybackState
                {
                    Available = true,
                    Status = status,
                    Title = title,
                    Artist = artist,
                    Source = source,
                    PositionMs = pos,
                    DurationMs = dur
                };
            }
        }
        catch
        {
            state = new MediaPlaybackState { Available = false, Status = "none" };
        }
        lock (_lock) _cache = (DateTime.UtcNow, state);
        return state;
    }
}
