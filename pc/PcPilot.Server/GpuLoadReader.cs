using System.Diagnostics;

namespace PcPilot.Server;

internal sealed class GpuLoadReader
{
    private readonly object _lock = new();
    private readonly List<PerformanceCounter> _counters = new();
    private DateTime _nextDiscover = DateTime.MinValue;
    private int _last;

    public int Read()
    {
        lock (_lock)
        {
            try
            {
                DateTime now = DateTime.UtcNow;
                if (now >= _nextDiscover)
                {
                    _nextDiscover = now.AddSeconds(8);
                    foreach (var c in _counters)
                    {
                        try { c.Dispose(); } catch { }
                    }
                    _counters.Clear();
                    var category = new PerformanceCounterCategory("GPU Engine");
                    foreach (string instance in category.GetInstanceNames())
                    {
                        if (!instance.Contains("engtype_3D", StringComparison.OrdinalIgnoreCase)) continue;
                        try
                        {
                            var counter = new PerformanceCounter("GPU Engine", "Utilization Percentage", instance, true);
                            counter.NextValue();
                            _counters.Add(counter);
                        }
                        catch
                        {
                        }
                    }
                }
                double sum = 0;
                foreach (var c in _counters)
                {
                    try { sum += c.NextValue(); } catch { }
                }
                if (_counters.Count > 0)
                    _last = Math.Clamp((int)Math.Round(sum), 0, 100);
            }
            catch
            {
            }
            return _last;
        }
    }
}
