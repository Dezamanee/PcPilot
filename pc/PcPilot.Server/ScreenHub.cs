namespace PcPilot.Server;

internal sealed class ScreenHub
{
    private readonly object _lock = new();
    private byte[]? _last;
    private DateTime _lastUtc = DateTime.MinValue;
    private string _report = "";
    private DateTime _reportUtc = DateTime.MinValue;

    public void Push(byte[] jpeg)
    {
        if (jpeg == null || jpeg.Length == 0) return;
        lock (_lock)
        {
            _last = jpeg;
            _lastUtc = DateTime.UtcNow;
        }
    }

    public void Clear()
    {
        lock (_lock)
        {
            _last = null;
            _lastUtc = DateTime.MinValue;
        }
    }

    public void Report(string text)
    {
        lock (_lock)
        {
            _report = text.Length > 500 ? text.Substring(0, 500) : text;
            _reportUtc = DateTime.UtcNow;
        }
    }

    public (string Text, int AgeMs) GetReport()
    {
        lock (_lock)
        {
            int age = _reportUtc == DateTime.MinValue
                ? -1
                : (int)(DateTime.UtcNow - _reportUtc).TotalMilliseconds;
            return (_report, age);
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
