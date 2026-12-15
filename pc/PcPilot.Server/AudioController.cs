using NAudio.CoreAudioApi;

namespace PcPilot.Server;

internal sealed class AudioState
{
    public int? Volume { get; set; }
    public bool? Muted { get; set; }
    public int? Mic { get; set; }
    public bool? MicMuted { get; set; }
}

internal sealed class AudioController
{
    private static MMDevice? Default(DataFlow flow)
    {
        try
        {
            using var enumerator = new MMDeviceEnumerator();
            if (!enumerator.HasDefaultAudioEndpoint(flow, Role.Multimedia)) return null;
            return enumerator.GetDefaultAudioEndpoint(flow, Role.Multimedia);
        }
        catch
        {
            return null;
        }
    }

    public AudioState GetState()
    {
        var state = new AudioState();
        try
        {
            using var d = Default(DataFlow.Render);
            if (d != null)
            {
                state.Volume = (int)Math.Round(d.AudioEndpointVolume.MasterVolumeLevelScalar * 100f);
                state.Muted = d.AudioEndpointVolume.Mute;
            }
        }
        catch { }

        try
        {
            using var d = Default(DataFlow.Capture);
            if (d != null)
            {
                state.Mic = (int)Math.Round(d.AudioEndpointVolume.MasterVolumeLevelScalar * 100f);
                state.MicMuted = d.AudioEndpointVolume.Mute;
            }
        }
        catch { }

        return state;
    }

    public void SetMasterVolume(int percent)
    {
        try
        {
            using var d = Default(DataFlow.Render);
            if (d == null) return;
            d.AudioEndpointVolume.MasterVolumeLevelScalar = Math.Clamp(percent, 0, 100) / 100f;
        }
        catch { }
    }

    public void SetMasterMute(bool mute)
    {
        try
        {
            using var d = Default(DataFlow.Render);
            if (d == null) return;
            d.AudioEndpointVolume.Mute = mute;
        }
        catch { }
    }

    public void SetMicVolume(int percent)
    {
        try
        {
            using var d = Default(DataFlow.Capture);
            if (d == null) return;
            d.AudioEndpointVolume.MasterVolumeLevelScalar = Math.Clamp(percent, 0, 100) / 100f;
        }
        catch { }
    }

    public void SetMicMute(bool mute)
    {
        try
        {
            using var d = Default(DataFlow.Capture);
            if (d == null) return;
            d.AudioEndpointVolume.Mute = mute;
        }
        catch { }
    }
}
