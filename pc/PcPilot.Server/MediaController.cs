using Windows.Media.Control;
using Windows.Storage.Streams;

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
    public bool HasArt { get; set; }
}

internal sealed class MediaController
{
    private readonly object _lock = new();
    private readonly object _artLock = new();
    private (DateTime At, MediaPlaybackState State)? _cache;
    private byte[]? _artBytes;
    private string _artKey = "";
    private string _artContentType = "image/jpeg";

    public bool HasArt
    {
        get { lock (_artLock) return _artBytes != null && _artBytes.Length > 0; }
    }

    public (byte[]? bytes, string contentType) GetArt()
    {
        lock (_artLock) return (_artBytes, _artContentType);
    }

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
                ClearArtIfChanged("");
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
                        string key = title + "|" + artist;
                        if (!string.Equals(key, _artKey, StringComparison.Ordinal))
                        {
                            byte[]? bytes = null;
                            string contentType = "image/jpeg";
                            try
                            {
                                if (props.Thumbnail != null)
                                {
                                    IRandomAccessStreamWithContentType stream = await props.Thumbnail.OpenReadAsync();
                                    uint size = (uint)stream.Size;
                                    if (size > 0 && size < 8_000_000)
                                    {
                                        using var reader = new DataReader(stream.GetInputStreamAt(0));
                                        await reader.LoadAsync(size);
                                        bytes = new byte[size];
                                        reader.ReadBytes(bytes);
                                        if (stream.ContentType != null
                                            && stream.ContentType.Contains("png", StringComparison.OrdinalIgnoreCase))
                                            contentType = "image/png";
                                    }
                                    try { stream.Dispose(); } catch { }
                                }
                            }
                            catch
                            {
                                bytes = null;
                            }
                            lock (_artLock)
                            {
                                _artKey = key;
                                _artBytes = bytes;
                                _artContentType = contentType;
                            }
                        }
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
                    DurationMs = dur,
                    HasArt = HasArt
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

    private void ClearArtIfChanged(string key)
    {
        lock (_artLock)
        {
            if (_artKey != key)
            {
                _artKey = key;
                _artBytes = null;
            }
        }
    }

    public async Task<bool> SeekAsync(long positionMs)
    {
        try
        {
            var manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
            var session = manager?.GetCurrentSession();
            if (session == null) return false;
            long ticks = Math.Max(0, positionMs) * 10000L;
            bool ok = await session.TryChangePlaybackPositionAsync(ticks);
            lock (_lock) _cache = null;
            return ok;
        }
        catch
        {
            return false;
        }
    }
}
