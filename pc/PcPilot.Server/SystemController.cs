using System.ComponentModel;
using System.Diagnostics;
using System.Net.NetworkInformation;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;

namespace PcPilot.Server;

internal sealed class SystemMetrics
{
    public bool Available { get; set; } = true;
    public int CpuPercent { get; set; }
    public int RamPercent { get; set; }
    public long RamUsedMb { get; set; }
    public long RamTotalMb { get; set; }
    public int DiskPercent { get; set; }
    public long DiskFreeGb { get; set; }
    public long DiskTotalGb { get; set; }
    public long NetDownKBps { get; set; }
    public long NetUpKBps { get; set; }
    public int GpuPercent { get; set; }
}

internal sealed class SystemProcessInfo
{
    public int Pid { get; set; }
    public string Name { get; set; } = "";
    public long MemMb { get; set; }
    public int CpuPercent { get; set; }
    public bool Protected { get; set; }
    public string Icon { get; set; } = "";
}

internal sealed class SystemSnapshot
{
    public SystemMetrics Metrics { get; set; } = new();
    public List<SystemProcessInfo> Processes { get; set; } = new();
}

internal sealed class SystemController
{
    [StructLayout(LayoutKind.Sequential)]
    private struct FILETIME
    {
        public uint dwLowDateTime;
        public uint dwHighDateTime;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MEMORYSTATUSEX
    {
        public uint dwLength;
        public uint dwMemoryLoad;
        public ulong ullTotalPhys;
        public ulong ullAvailPhys;
        public ulong ullTotalPageFile;
        public ulong ullAvailPageFile;
        public ulong ullTotalVirtual;
        public ulong ullAvailVirtual;
        public ulong ullAvailExtendedVirtual;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct SHFILEINFO
    {
        public IntPtr hIcon;
        public int iIcon;
        public uint dwAttributes;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)]
        public string szDisplayName;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 80)]
        public string szTypeName;
    }

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GetSystemTimes(out FILETIME idleTime, out FILETIME kernelTime, out FILETIME userTime);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GlobalMemoryStatusEx(ref MEMORYSTATUSEX buffer);

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern IntPtr SHGetFileInfo(string pszPath, uint dwFileAttributes, ref SHFILEINFO psfi,
        uint cbFileInfo, uint uFlags);

    [DllImport("user32.dll")]
    private static extern bool DestroyIcon(IntPtr hIcon);

    private const uint ShgfiIcon = 0x100;
    private const uint ShgfiLargeIcon = 0x0;

    private static readonly HashSet<string> ProtectedNames = new(StringComparer.OrdinalIgnoreCase)
    {
        "System", "Registry", "smss", "csrss", "wininit", "services", "lsass", "winlogon",
        "fontdrvhost", "dwm", "svchost", "MemCompression", "MsMpEng", "Sihost", "taskhostw",
        "Memory Compression", "PcPilot.Server"
    };

    private readonly object _lock = new();
    private readonly AmdController _amd;

    private ulong _prevIdle;
    private ulong _prevKernel;
    private ulong _prevUser;
    private bool _hasCpuPrev;

    private long _prevNetRx;
    private long _prevNetTx;
    private long _prevNetTicks;
    private bool _hasNetPrev;

    private Dictionary<int, long> _prevProcCpuTicks = new();
    private long _prevProcTicks;

    private readonly object _iconLock = new();
    private readonly Dictionary<string, byte[]> _iconCache = new();
    private readonly Dictionary<int, (string Name, string Exe)> _exeCache = new();

    public SystemController(AmdController amd)
    {
        _amd = amd;
    }

    private static ulong ToUInt64(FILETIME ft)
    {
        return ((ulong)ft.dwHighDateTime << 32) | ft.dwLowDateTime;
    }

    private int ReadCpuPercent()
    {
        try
        {
            if (!GetSystemTimes(out FILETIME idle, out FILETIME kernel, out FILETIME user)) return 0;
            ulong id = ToUInt64(idle);
            ulong ke = ToUInt64(kernel);
            ulong us = ToUInt64(user);
            if (!_hasCpuPrev)
            {
                _prevIdle = id;
                _prevKernel = ke;
                _prevUser = us;
                _hasCpuPrev = true;
                return 0;
            }
            ulong di = id - _prevIdle;
            ulong dk = ke - _prevKernel;
            ulong du = us - _prevUser;
            _prevIdle = id;
            _prevKernel = ke;
            _prevUser = us;
            ulong total = dk + du;
            if (total == 0) return 0;
            double busy = total > di ? (double)(total - di) / total * 100.0 : 0;
            return Math.Clamp((int)Math.Round(busy), 0, 100);
        }
        catch
        {
            return 0;
        }
    }

    private static void ReadMemory(SystemMetrics metrics)
    {
        try
        {
            var ms = new MEMORYSTATUSEX { dwLength = (uint)Marshal.SizeOf(typeof(MEMORYSTATUSEX)) };
            if (!GlobalMemoryStatusEx(ref ms)) return;
            long totalMb = (long)(ms.ullTotalPhys / (1024UL * 1024UL));
            long availMb = (long)(ms.ullAvailPhys / (1024UL * 1024UL));
            long usedMb = Math.Max(0, totalMb - availMb);
            metrics.RamTotalMb = totalMb;
            metrics.RamUsedMb = usedMb;
            metrics.RamPercent = totalMb > 0 ? (int)Math.Round(usedMb * 100.0 / totalMb) : 0;
        }
        catch
        {
        }
    }

    private static void ReadDisk(SystemMetrics metrics)
    {
        try
        {
            string root = Path.GetPathRoot(Environment.SystemDirectory) ?? "C:\\";
            var drive = new DriveInfo(root);
            if (!drive.IsReady) return;
            long total = drive.TotalSize;
            long free = drive.TotalFreeSpace;
            metrics.DiskTotalGb = total / (1024L * 1024L * 1024L);
            metrics.DiskFreeGb = free / (1024L * 1024L * 1024L);
            metrics.DiskPercent = total > 0 ? (int)Math.Round((total - free) * 100.0 / total) : 0;
        }
        catch
        {
        }
    }

    private void ReadNetwork(SystemMetrics metrics)
    {
        long rx = 0;
        long tx = 0;
        try
        {
            foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (ni.OperationalStatus != OperationalStatus.Up) continue;
                if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                try
                {
                    var stats = ni.GetIPStatistics();
                    rx += stats.BytesReceived;
                    tx += stats.BytesSent;
                }
                catch
                {
                }
            }
        }
        catch
        {
        }

        long now = Stopwatch.GetTimestamp();
        if (_hasNetPrev)
        {
            double sec = (now - _prevNetTicks) / (double)Stopwatch.Frequency;
            if (sec > 0.1)
            {
                long drx = Math.Max(0, rx - _prevNetRx);
                long dtx = Math.Max(0, tx - _prevNetTx);
                metrics.NetDownKBps = (long)Math.Round(drx / sec / 1024.0);
                metrics.NetUpKBps = (long)Math.Round(dtx / sec / 1024.0);
            }
        }
        _prevNetRx = rx;
        _prevNetTx = tx;
        _prevNetTicks = now;
        _hasNetPrev = true;
    }

    private List<SystemProcessInfo> ReadProcesses()
    {
        var result = new List<SystemProcessInfo>(80);
        Process[] all;
        try
        {
            all = Process.GetProcesses();
        }
        catch
        {
            return result;
        }

        var items = new List<(Process Proc, int Pid, string Name, long MemMb)>(all.Length);
        foreach (Process p in all)
        {
            try
            {
                int pid = p.Id;
                string name = p.ProcessName;
                long mem = 0;
                try { mem = p.WorkingSet64 / (1024 * 1024); } catch { }
                items.Add((p, pid, name, mem));
            }
            catch
            {
                try { p.Dispose(); } catch { }
            }
        }

        items.Sort((a, b) => b.MemMb.CompareTo(a.MemMb));
        int limit = Math.Min(items.Count, 70);
        long now = Stopwatch.GetTimestamp();
        double elapsedSec = _prevProcTicks > 0 ? (now - _prevProcTicks) / (double)Stopwatch.Frequency : 0;
        int cores = Math.Max(1, Environment.ProcessorCount);
        int selfPid = Environment.ProcessId;
        var newPrev = new Dictionary<int, long>(limit);

        for (int i = 0; i < items.Count; i++)
        {
            var it = items[i];
            try
            {
                if (i < limit)
                {
                    long ticks = 0;
                    bool gotTicks = false;
                    try
                    {
                        ticks = it.Proc.TotalProcessorTime.Ticks;
                        gotTicks = true;
                    }
                    catch
                    {
                    }
                    int cpuPct = 0;
                    if (gotTicks && elapsedSec > 0.2 && _prevProcCpuTicks.TryGetValue(it.Pid, out long prevTicks))
                    {
                        double deltaSec = (ticks - prevTicks) / 10000000.0;
                        double pct = deltaSec / elapsedSec / cores * 100.0;
                        cpuPct = Math.Clamp((int)Math.Round(pct), 0, 100);
                    }
                    if (gotTicks) newPrev[it.Pid] = ticks;
                    bool isProtected = it.Pid <= 4 || it.Pid == selfPid || ProtectedNames.Contains(it.Name);
                    string exe = GetExePath(it.Proc, it.Pid, it.Name);
                    string iconKey = "";
                    if (exe.Length > 0)
                    {
                        iconKey = HashKey(exe);
                        EnsureIcon(iconKey, exe);
                    }
                    result.Add(new SystemProcessInfo
                    {
                        Pid = it.Pid,
                        Name = it.Name,
                        MemMb = it.MemMb,
                        CpuPercent = cpuPct,
                        Protected = isProtected,
                        Icon = iconKey
                    });
                }
            }
            catch
            {
            }
            finally
            {
                try { it.Proc.Dispose(); } catch { }
            }
        }

        var alivePids = new HashSet<int>();
        foreach (var r in result) alivePids.Add(r.Pid);
        var stale = new List<int>();
        foreach (var pid in _exeCache.Keys)
        {
            if (!alivePids.Contains(pid)) stale.Add(pid);
        }
        foreach (var pid in stale) _exeCache.Remove(pid);

        _prevProcCpuTicks = newPrev;
        _prevProcTicks = now;
        return result;
    }

    private string GetExePath(Process p, int pid, string name)
    {
        if (_exeCache.TryGetValue(pid, out var cached) && cached.Name.Equals(name, StringComparison.OrdinalIgnoreCase))
            return cached.Exe;
        string exe = "";
        try
        {
            exe = p.MainModule?.FileName ?? "";
        }
        catch
        {
        }
        if (exe.Length == 0)
        {
            try
            {
                string fallback = Path.Combine(Environment.SystemDirectory, name + ".exe");
                if (File.Exists(fallback)) exe = fallback;
            }
            catch
            {
            }
        }
        _exeCache[pid] = (name, exe);
        return exe;
    }

    private static string HashKey(string text)
    {
        byte[] hash = SHA1.HashData(Encoding.UTF8.GetBytes(text.ToLowerInvariant()));
        return Convert.ToHexString(hash).Substring(0, 16).ToLowerInvariant();
    }

    private void EnsureIcon(string key, string exe)
    {
        lock (_iconLock)
        {
            if (_iconCache.ContainsKey(key)) return;
            byte[] png = ExtractIconPng(exe) ?? Array.Empty<byte>();
            _iconCache[key] = png;
        }
    }

    public byte[]? GetIcon(string key)
    {
        if (string.IsNullOrEmpty(key)) return null;
        lock (_iconLock)
        {
            if (_iconCache.TryGetValue(key, out byte[]? png) && png.Length > 0) return png;
        }
        return null;
    }

    private static byte[]? ExtractIconPng(string exePath)
    {
        try
        {
            if (!File.Exists(exePath)) return null;
            var info = new SHFILEINFO();
            IntPtr r = SHGetFileInfo(exePath, 0, ref info, (uint)Marshal.SizeOf(typeof(SHFILEINFO)),
                ShgfiIcon | ShgfiLargeIcon);
            if (r == IntPtr.Zero || info.hIcon == IntPtr.Zero) return null;
            try
            {
                using var icon = System.Drawing.Icon.FromHandle(info.hIcon);
                using var bmp = icon.ToBitmap();
                using var ms = new MemoryStream();
                bmp.Save(ms, System.Drawing.Imaging.ImageFormat.Png);
                return ms.ToArray();
            }
            finally
            {
                DestroyIcon(info.hIcon);
            }
        }
        catch
        {
            return null;
        }
    }

    public SystemSnapshot GetSnapshot()
    {
        lock (_lock)
        {
            var snapshot = new SystemSnapshot();
            snapshot.Metrics.CpuPercent = ReadCpuPercent();
            ReadMemory(snapshot.Metrics);
            ReadDisk(snapshot.Metrics);
            ReadNetwork(snapshot.Metrics);
            try
            {
                var amd = _amd.GetState();
                if (amd.Load.HasValue) snapshot.Metrics.GpuPercent = Math.Clamp(amd.Load.Value, 0, 100);
            }
            catch
            {
            }
            snapshot.Processes = ReadProcesses();
            return snapshot;
        }
    }

    public (bool Ok, string? Error) KillProcess(int pid)
    {
        if (pid <= 4) return (false, "Системный процесс защищён");
        try
        {
            using var p = Process.GetProcessById(pid);
            string name = "";
            try { name = p.ProcessName; } catch { }
            if (pid == Environment.ProcessId || ProtectedNames.Contains(name))
                return (false, "Системный процесс защищён");
            p.Kill();
            return (true, null);
        }
        catch (ArgumentException)
        {
            return (false, "Процесс уже завершён");
        }
        catch (Win32Exception e)
        {
            if (e.NativeErrorCode == 5) return (false, "Недостаточно прав (нужен запуск от администратора)");
            return (false, "Ошибка: " + e.Message);
        }
        catch (Exception e)
        {
            return (false, "Ошибка: " + e.Message);
        }
    }
}
