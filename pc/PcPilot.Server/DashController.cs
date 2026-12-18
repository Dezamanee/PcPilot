using System.Diagnostics;
using System.Runtime.InteropServices;

namespace PcPilot.Server;

internal sealed class DashController
{
    private const uint INPUT_KEYBOARD = 1;
    private const uint KEYEVENTF_KEYUP = 0x0002;

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT
    {
        public uint type;
        public InputUnion U;
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT mi;
        [FieldOffset(0)] public KEYBDINPUT ki;
        [FieldOffset(0)] public HARDWAREINPUT hi;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT
    {
        public int dx;
        public int dy;
        public uint mouseData;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT
    {
        public ushort wVk;
        public ushort wScan;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct HARDWAREINPUT
    {
        public uint uMsg;
        public ushort wParamL;
        public ushort wParamH;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    [DllImport("psapi.dll")]
    private static extern bool EmptyWorkingSet(IntPtr hProcess);

    [DllImport("user32.dll")]
    private static extern bool ShowWindowAsync(IntPtr hWnd, int nCmdShow);

    [DllImport("user32.dll")]
    private static extern bool SetForegroundWindow(IntPtr hWnd);

    private readonly object _gate = new();
    private readonly SystemController _system;
    private readonly AmdController _amd;
    private readonly ObsController _obs;
    private readonly AudioController _audio;
    private readonly FpsController _fps;
    private readonly MediaController _media = new();
    private System.Threading.Timer? _shutdownTimer;
    private DateTime? _shutdownAtUtc;
    private readonly string _clipboardFile;

    public DashController(SystemController system, AmdController amd, ObsController obs, AudioController audio,
        FpsController fps)
    {
        _system = system;
        _amd = amd;
        _obs = obs;
        _audio = audio;
        _fps = fps;
        _clipboardFile = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PcPilot", "clipboard.txt");
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(_clipboardFile)!);
        }
        catch
        {
        }
    }

    private object ShutdownInfo()
    {
        lock (_gate)
        {
            int? remaining = null;
            if (_shutdownAtUtc.HasValue)
                remaining = (int)Math.Max(0, (_shutdownAtUtc.Value - DateTime.UtcNow).TotalSeconds);
            return new
            {
                scheduled = _shutdownAtUtc.HasValue,
                remainingSec = remaining
            };
        }
    }

    public (bool ok, string? error) ScheduleShutdown(int minutes)
    {
        if (minutes <= 0) return Cancelled();
        int seconds = Math.Clamp(minutes * 60, 30, 24 * 3600);
        try
        {
            Process.Start(new ProcessStartInfo("shutdown.exe", "/s /t " + seconds)
            {
                UseShellExecute = false,
                CreateNoWindow = true
            });
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
        lock (_gate)
        {
            _shutdownAtUtc = DateTime.UtcNow.AddSeconds(seconds);
            _shutdownTimer?.Dispose();
            _shutdownTimer = new System.Threading.Timer(_ =>
            {
                lock (_gate) _shutdownAtUtc = null;
            }, null, seconds * 1000 + 2000, Timeout.Infinite);
        }
        return (true, null);
    }

    public (bool ok, string? error) Cancelled()
    {
        try
        {
            Process.Start(new ProcessStartInfo("shutdown.exe", "/a")
            {
                UseShellExecute = false,
                CreateNoWindow = true
            })?.WaitForExit(3000);
        }
        catch
        {
        }
        lock (_gate)
        {
            _shutdownAtUtc = null;
            _shutdownTimer?.Dispose();
            _shutdownTimer = null;
        }
        return (true, null);
    }

    private static INPUT KeyInput(ushort vk, bool up)
    {
        return new INPUT
        {
            type = INPUT_KEYBOARD,
            U = new InputUnion
            {
                ki = new KEYBDINPUT
                {
                    wVk = vk,
                    wScan = 0,
                    dwFlags = up ? KEYEVENTF_KEYUP : 0,
                    time = 0,
                    dwExtraInfo = IntPtr.Zero
                }
            }
        };
    }

    public bool Hotkey(string combo)
    {
        if (string.IsNullOrWhiteSpace(combo)) return false;
        var keys = new List<ushort>();
        foreach (string raw in combo.Split('+', StringSplitOptions.RemoveEmptyEntries))
        {
            string part = raw.Trim().ToLowerInvariant();
            ushort vk;
            switch (part)
            {
                case "win":
                case "lwin":
                case "meta":
                case "super": vk = 0x5B; break;
                case "ctrl":
                case "control": vk = 0x11; break;
                case "alt": vk = 0x12; break;
                case "shift": vk = 0x10; break;
                case "esc":
                case "escape": vk = 0x1B; break;
                case "tab": vk = 0x09; break;
                case "space": vk = 0x20; break;
                case "enter":
                case "return": vk = 0x0D; break;
                case "backspace": vk = 0x08; break;
                case "delete":
                case "del": vk = 0x2E; break;
                case "insert":
                case "ins": vk = 0x2D; break;
                case "home": vk = 0x24; break;
                case "end": vk = 0x23; break;
                case "pageup":
                case "pgup": vk = 0x21; break;
                case "pagedown":
                case "pgdn": vk = 0x22; break;
                case "up": vk = 0x26; break;
                case "down": vk = 0x28; break;
                case "left": vk = 0x25; break;
                case "right": vk = 0x27; break;
                case "printscreen":
                case "prtsc":
                case "snapshot": vk = 0x2C; break;
                case "f1": vk = 0x70; break;
                case "f2": vk = 0x71; break;
                case "f3": vk = 0x72; break;
                case "f4": vk = 0x73; break;
                case "f5": vk = 0x74; break;
                case "f6": vk = 0x75; break;
                case "f7": vk = 0x76; break;
                case "f8": vk = 0x77; break;
                case "f9": vk = 0x78; break;
                case "f10": vk = 0x79; break;
                case "f11": vk = 0x7A; break;
                case "f12": vk = 0x7B; break;
                default:
                    if (part.Length == 1)
                    {
                        char ch = char.ToUpperInvariant(part[0]);
                        if ((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')) vk = ch;
                        else return false;
                    }
                    else return false;
                    break;
            }
            if (!keys.Contains(vk)) keys.Add(vk);
        }
        if (keys.Count == 0) return false;
        lock (_gate)
        {
            try
            {
                var inputs = new List<INPUT>();
                foreach (ushort vk in keys) inputs.Add(KeyInput(vk, false));
                for (int i = keys.Count - 1; i >= 0; i--) inputs.Add(KeyInput(keys[i], true));
                uint sent = SendInput((uint)inputs.Count, inputs.ToArray(), Marshal.SizeOf(typeof(INPUT)));
                return sent > 0;
            }
            catch
            {
                return false;
            }
        }
    }

    public bool Media(string action)
    {
        ushort? vk = (action ?? "").Trim().ToLowerInvariant() switch
        {
            "playpause" or "play" or "pause" => (ushort)0xB3,
            "next" => (ushort)0xB0,
            "prev" => (ushort)0xB1,
            "stop" => (ushort)0xB2,
            _ => null
        };
        if (vk == null) return false;
        lock (_gate)
        {
            try
            {
                var arr = new[] { KeyInput(vk.Value, false), KeyInput(vk.Value, true) };
                return SendInput((uint)arr.Length, arr, Marshal.SizeOf(typeof(INPUT))) == arr.Length;
            }
            catch
            {
                return false;
            }
        }
    }

    public object ClipboardGet()
    {
        string text = "";
        var th = new Thread(() =>
        {
            try
            {
                if (System.Windows.Forms.Clipboard.ContainsText())
                    text = System.Windows.Forms.Clipboard.GetText() ?? "";
            }
            catch
            {
            }
        });
        th.SetApartmentState(ApartmentState.STA);
        th.IsBackground = true;
        th.Start();
        th.Join(1500);
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(_clipboardFile)!);
            File.WriteAllText(_clipboardFile, text);
        }
        catch
        {
        }
        return new { ok = true, text };
    }

    public (bool ok, string? error) ClipboardSetText(string? text)
    {
        string value = text ?? "";
        bool clipOk = false;
        var th = new Thread(() =>
        {
            try
            {
                System.Windows.Forms.Clipboard.SetText(value);
                clipOk = true;
            }
            catch
            {
            }
        });
        th.SetApartmentState(ApartmentState.STA);
        th.IsBackground = true;
        th.Start();
        th.Join(1500);
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(_clipboardFile)!);
            File.WriteAllText(_clipboardFile, value);
        }
        catch
        {
        }
        return clipOk ? (true, null) : (false, "Не удалось записать в буфер обмена Windows");
    }

    public (bool ok, long freedMb) TrimMemory()
    {
        var procs = Process.GetProcesses();
        int self = Environment.ProcessId;
        long before = 0;
        foreach (var p in procs)
        {
            if (p.Id == self || p.Id <= 4) continue;
            try { before += p.WorkingSet64; } catch { }
        }
        foreach (var p in procs)
        {
            if (p.Id == self || p.Id <= 4) continue;
            try { EmptyWorkingSet(p.Handle); } catch { }
        }
        Thread.Sleep(150);
        long after = 0;
        foreach (var p in procs)
        {
            try { after += p.WorkingSet64; } catch { }
            try { p.Dispose(); } catch { }
        }
        long freed = Math.Max(0, (before - after) / (1024 * 1024));
        return (true, freed);
    }

    public object RunningProcesses()
    {
        var list = new List<object>();
        foreach (var p in Process.GetProcesses())
        {
            try
            {
                if (p.MainWindowHandle == IntPtr.Zero)
                {
                    p.Dispose();
                    continue;
                }
                string title = p.MainWindowTitle;
                if (string.IsNullOrWhiteSpace(title))
                {
                    p.Dispose();
                    continue;
                }
                list.Add(new
                {
                    name = p.ProcessName,
                    title,
                    pid = p.Id,
                    memMb = p.WorkingSet64 / (1024 * 1024)
                });
                p.Dispose();
            }
            catch
            {
                try { p.Dispose(); } catch { }
            }
        }
        return new { items = list };
    }

    public (bool ok, string? error) FocusProcess(int pid)
    {
        if (pid <= 0) return (false, "Не указан процесс");
        try
        {
            using var p = Process.GetProcessById(pid);
            IntPtr h = p.MainWindowHandle;
            if (h != IntPtr.Zero)
            {
                ShowWindowAsync(h, 9);
                SetForegroundWindow(h);
            }
            return (true, null);
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    public bool StopByName(string name)
    {
        if (string.IsNullOrWhiteSpace(name)) return false;
        try
        {
            foreach (var p in Process.GetProcessesByName(name))
            {
                try { p.Kill(); } catch { }
                try { p.Dispose(); } catch { }
            }
            return true;
        }
        catch
        {
            return false;
        }
    }

    public bool LaunchByName(string name)
    {
        if (string.IsNullOrWhiteSpace(name)) return false;
        try
        {
            Process.Start(new ProcessStartInfo(name) { UseShellExecute = true });
            return true;
        }
        catch
        {
            return false;
        }
    }

    public (bool ok, long freedMb, List<string> closed) Prepare(IEnumerable<string> closeNames)
    {
        var closed = new List<string>();
        foreach (string n in closeNames)
        {
            if (string.IsNullOrWhiteSpace(n)) continue;
            if (StopByName(n.Trim())) closed.Add(n.Trim());
        }
        var (_, freed) = TrimMemory();
        return (true, freed, closed);
    }

    public (bool ok, string? error) ScreenshotToClipboard()
    {
        return (Hotkey("win+printscreen"), null);
    }

    public async Task<object> BuildDashAsync(double? lat, double? lon, WeatherController weather)
    {
        var sys = _system.GetSnapshot();
        var gpu = _amd.GetState();
        var audio = _audio.GetState();
        var obs = _obs.GetState();
        var fps = _fps.GetSnapshot();
        var weatherObj = await weather.GetAsync(lat, lon);
        MediaPlaybackState media = await _media.GetAsync();

        return new
        {
            name = Environment.MachineName,
            cpu = new { percent = sys.Metrics.CpuPercent },
            gpu = new
            {
                available = gpu.Available,
                temperature = gpu.Temperature,
                load = gpu.Load,
                clock = gpu.Clock,
                fanPercent = gpu.FanPercent,
                fanRpm = gpu.FanRpm
            },
            memory = new
            {
                percent = sys.Metrics.RamPercent,
                usedMb = sys.Metrics.RamUsedMb,
                totalMb = sys.Metrics.RamTotalMb
            },
            disk = new
            {
                percent = sys.Metrics.DiskPercent,
                freeGb = sys.Metrics.DiskFreeGb,
                totalGb = sys.Metrics.DiskTotalGb
            },
            net = new { downKBps = sys.Metrics.NetDownKBps, upKBps = sys.Metrics.NetUpKBps },
            fps = new { available = fps.Available, fps = fps.Fps },
            audio = new
            {
                available = audio.Volume.HasValue || audio.Muted.HasValue || audio.Mic.HasValue || audio.MicMuted.HasValue,
                volume = audio.Volume,
                muted = audio.Muted,
                mic = audio.Mic,
                micMuted = audio.MicMuted
            },
            obs = new
            {
                connected = obs.Connected,
                streaming = obs.Streaming,
                recording = obs.Recording,
                replay = obs.Replay,
                scene = obs.Scene,
                scenes = obs.Scenes
            },
            media = new
            {
                available = media.Available,
                status = media.Status,
                title = media.Title,
                artist = media.Artist,
                source = media.Source,
                positionMs = media.PositionMs,
                durationMs = media.DurationMs,
                hasArt = media.HasArt
            },
            weather = weatherObj,
            shutdown = ShutdownInfo()
        };
    }

    public async Task<object> MediaStatusObjectAsync()
    {
        MediaPlaybackState m = await _media.GetAsync();
        return new
        {
            available = m.Available,
            status = m.Status,
            title = m.Title,
            artist = m.Artist,
            source = m.Source,
            positionMs = m.PositionMs,
            durationMs = m.DurationMs,
            hasArt = m.HasArt
        };
    }

    public Task<bool> MediaSeekAsync(long positionMs)
    {
        return _media.SeekAsync(positionMs);
    }

    public (byte[]? bytes, string contentType) MediaArt()
    {
        return _media.GetArt();
    }
}
