namespace PcPilot.Server;

internal sealed class ScreenHub
{
    private readonly object _lock = new();
    private byte[]? _last;
    private DateTime _lastUtc = DateTime.MinValue;

    public void Push(byte[] jpeg)
    {
        if (jpeg == null || jpeg.Length == 0) return;
        lock (_lock)
        {
            _last = jpeg;
            _lastUtc = DateTime.UtcNow;
        }
    }

    public (byte[]? Jpeg, int AgeMs) GetLatest()
    {
        lock (_lock)
        {
            int age = _lastUtc == DateTime.MinValue
                ? -1
                : (int)(DateTime.UtcNow - _lastUtc).TotalMilliseconds;
            return (_last, age);
        }
    }
}
