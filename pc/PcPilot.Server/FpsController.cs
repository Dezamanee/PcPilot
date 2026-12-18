using System.IO.MemoryMappedFiles;

namespace PcPilot.Server;

internal sealed class FpsSnapshot
{
    public bool Available { get; set; }
    public int? Fps { get; set; }
}

internal sealed class FpsController
{
    private readonly object _lock = new();
    private (DateTime At, FpsSnapshot Snap)? _cache;

    public FpsSnapshot GetSnapshot()
    {
        lock (_lock)
        {
            DateTime now = DateTime.UtcNow;
            if (_cache.HasValue && (now - _cache.Value.At).TotalMilliseconds < 500) return _cache.Value.Snap;
            FpsSnapshot snap = ReadRtss();
            _cache = (now, snap);
            return snap;
        }
    }

    private static FpsSnapshot ReadRtss()
    {
        try
        {
            using var mmf = MemoryMappedFile.OpenExisting("RTSSSharedMemoryV2");
            using var view = mmf.CreateViewAccessor(0, 0, MemoryMappedFileAccess.Read);
            int sig = view.ReadInt32(0);
            if (sig != 0x52545353) return new FpsSnapshot();
            int entrySize = view.ReadInt32(8);
            int arrOffset = view.ReadInt32(12);
            int arrSize = view.ReadInt32(16);
            if (entrySize < 300 || arrSize <= 0 || arrSize > 512) return new FpsSnapshot();
            int bestFps = -1;
            long bestTime = -1;
            for (int i = 0; i < arrSize; i++)
            {
                long off = arrOffset + (long)i * entrySize;
                int pid = view.ReadInt32(off);
                if (pid == 0) continue;
                long time0 = view.ReadUInt32(off + 268);
                long time1 = view.ReadUInt32(off + 272);
                long frames = view.ReadUInt32(off + 276);
                if (frames <= 0 || time1 <= time0) continue;
                if (time1 < bestTime) continue;
                double fps = frames * 1000.0 / Math.Max(1, time1 - time0);
                if (fps < 0 || fps > 2000) continue;
                bestTime = time1;
                bestFps = (int)Math.Round(fps);
            }
            if (bestFps >= 0) return new FpsSnapshot { Available = true, Fps = bestFps };
        }
        catch
        {
        }
        return new FpsSnapshot();
    }

    public object BuildObject()
    {
        var s = GetSnapshot();
        return new { available = s.Available, fps = s.Fps };
    }
}
