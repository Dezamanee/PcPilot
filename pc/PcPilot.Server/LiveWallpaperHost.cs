using System.Runtime.InteropServices;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;

namespace PcPilot.Server;

internal sealed class LiveWallpaperHost : IDisposable
{
    private Thread? _thread;
    private HwndSource? _source;
    private Dispatcher? _dispatcher;
    private volatile string? _lastError;
    private IntPtr _worker;
    private IntPtr _hwnd;
    private readonly List<IntPtr> _hidden = new();

    public bool Running => _thread != null && _thread.IsAlive && _lastError == null;
    public string? LastError => _lastError;

    private static void Log(string msg)
    {
        try
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PcPilot");
            Directory.CreateDirectory(dir);
            File.AppendAllText(Path.Combine(dir, "live-wallpaper.log"),
                DateTime.Now.ToString("HH:mm:ss.fff") + " " + msg + Environment.NewLine);
        }
        catch
        {
        }
    }

    public bool Start(string path, int fit, bool muted)
    {
        Stop();
        _lastError = null;
        Log("START " + path + " fit=" + fit + " mute=" + muted);
        using var ready = new ManualResetEventSlim(false);
        var t = new Thread(() =>
        {
            try
            {
                RunWindow(path, fit, muted, ready);
            }
            catch (Exception ex)
            {
                _lastError = ex.Message;
                Log("EXCEPTION " + ex);
                ready.Set();
            }
        })
        {
            IsBackground = true,
            Name = "PcPilotLiveWallpaper"
        };
        t.SetApartmentState(ApartmentState.STA);
        _thread = t;
        t.Start();
        ready.Wait(10000);
        if (_lastError != null) return false;
        return t.IsAlive;
    }

    public void Stop()
    {
        var t = _thread;
        var d = _dispatcher;
        _thread = null;
        _dispatcher = null;
        _source = null;
        _hwnd = IntPtr.Zero;
        if (d != null)
        {
            try
            {
                d.BeginInvoke(new Action(() =>
                {
                    try { _source?.Dispose(); } catch { }
                    try { Dispatcher.CurrentDispatcher.InvokeShutdown(); } catch { }
                }));
            }
            catch { }
        }
        if (t != null && t.IsAlive && t != Thread.CurrentThread)
        {
            try { t.Join(4000); } catch { }
        }
        RestoreHidden();
        _worker = IntPtr.Zero;
    }

    private void RestoreHidden()
    {
        foreach (IntPtr h in _hidden)
        {
            try { if (h != IntPtr.Zero && IsWindow(h)) ShowWindow(h, SW_SHOW); } catch { }
        }
        _hidden.Clear();
    }

    private void RunWindow(string path, int fit, bool muted, ManualResetEventSlim ready)
    {
        IntPtr worker = FindDesktopWorkerW();
        int x = GetSystemMetrics(SM_XVIRTUALSCREEN);
        int y = GetSystemMetrics(SM_YVIRTUALSCREEN);
        int w = Math.Max(1, GetSystemMetrics(SM_CXVIRTUALSCREEN));
        int h = Math.Max(1, GetSystemMetrics(SM_CYVIRTUALSCREEN));
        Log("worker=" + worker + " rect=" + x + "," + y + " " + w + "x" + h);

        int style = unchecked((int)(WS_CHILD | WS_VISIBLE | WS_CLIPSIBLINGS | WS_CLIPCHILDREN));
        var prms = new HwndSourceParameters("PcPilotLiveWallpaper")
        {
            ParentWindow = worker,
            WindowStyle = style,
            PositionX = x,
            PositionY = y,
            Width = w,
            Height = h
        };
        var source = new HwndSource(prms);
        IntPtr hwnd = source.Handle;
        _source = source;
        _dispatcher = Dispatcher.CurrentDispatcher;
        _worker = worker;
        _hwnd = hwnd;

        var root = new Grid
        {
            Background = System.Windows.Media.Brushes.Black,
            Width = w,
            Height = h,
            HorizontalAlignment = System.Windows.HorizontalAlignment.Stretch,
            VerticalAlignment = System.Windows.VerticalAlignment.Stretch
        };
        source.RootVisual = root;

        string ext = Path.GetExtension(path).ToLowerInvariant();
        if (ext == ".gif")
        {
            var pb = new System.Windows.Forms.PictureBox
            {
                Dock = System.Windows.Forms.DockStyle.Fill,
                SizeMode = System.Windows.Forms.PictureBoxSizeMode.Zoom,
                BackColor = System.Drawing.Color.Black
            };
            try
            {
                pb.Image = System.Drawing.Image.FromFile(path);
            }
            catch (Exception ex)
            {
                _lastError = "Не удалось открыть GIF: " + ex.Message;
                ready.Set();
                return;
            }
            var host = new System.Windows.Forms.Integration.WindowsFormsHost();
            host.Child = pb;
            root.Children.Add(host);
        }
        else
        {
            Stretch stretch = fit switch
            {
                4 => Stretch.UniformToFill,
                3 => Stretch.Uniform,
                2 => Stretch.Fill,
                _ => Stretch.Uniform
            };
            var media = new MediaElement
            {
                Stretch = stretch,
                LoadedBehavior = MediaState.Manual,
                UnloadedBehavior = MediaState.Manual,
                IsMuted = muted,
                Volume = muted ? 0 : 1,
                ScrubbingEnabled = false
            };
            bool started = false;
            media.MediaOpened += (_, _) =>
            {
                Log("MediaOpened");
                if (started) return;
                started = true;
                media.Position = TimeSpan.Zero;
                media.Play();
            };
            media.MediaEnded += (_, _) =>
            {
                media.Position = TimeSpan.Zero;
                media.Play();
            };
            media.MediaFailed += (_, e) =>
            {
                _lastError = "Не удалось воспроизвести видео: " + (e.ErrorException?.Message ?? "формат не поддерживается");
                Log("MediaFailed " + e.ErrorException?.Message);
            };
            media.Source = new Uri(path, UriKind.Absolute);
            media.Loaded += (_, _) =>
            {
                Log("MediaElement Loaded");
                media.Play();
            };
            root.Children.Add(media);
            Log("MediaElement added");
            var diag = new DispatcherTimer(DispatcherPriority.Background)
            {
                Interval = TimeSpan.FromSeconds(1.5)
            };
            int diagTicks = 0;
            diag.Tick += (_, _) =>
            {
                diagTicks++;
                Log("diag root=" + root.ActualWidth + "x" + root.ActualHeight
                    + " loaded=" + media.IsLoaded
                    + " buffering=" + media.IsBuffering
                    + " natural=" + media.NaturalVideoWidth + "x" + media.NaturalVideoHeight);
                if (diagTicks >= 5) diag.Stop();
            };
            diag.Start();
        }

        EnsureOnTop();
        var timer = new DispatcherTimer(DispatcherPriority.Background)
        {
            Interval = TimeSpan.FromMilliseconds(1500)
        };
        timer.Tick += (_, _) => EnsureOnTop();
        timer.Start();
        Log("hwnd=" + hwnd + " running");
        ready.Set();
        Dispatcher.Run();
    }

    private void EnsureOnTop()
    {
        try
        {
            IntPtr hwnd = _hwnd;
            if (hwnd == IntPtr.Zero || !IsWindow(hwnd) || _worker == IntPtr.Zero) return;
            EnumChildWindows(_worker, (h, _) =>
            {
                if (h == hwnd) return true;
                if (!IsWindowVisible(h)) return true;
                var sb = new StringBuilder(128);
                GetClassName(h, sb, sb.Capacity);
                string cls = sb.ToString();
                if (cls.Contains("PcPilotLive")) return true;
                ShowWindow(h, SW_HIDE);
                if (!_hidden.Contains(h)) _hidden.Add(h);
                Log("hid sibling " + cls);
                return true;
            }, IntPtr.Zero);
            SetWindowPos(hwnd, IntPtr.Zero, 0, 0, 0, 0,
                SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW);
        }
        catch
        {
        }
    }

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern IntPtr FindWindow(string? lpClassName, string? lpWindowName);

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern IntPtr FindWindowEx(IntPtr hwndParent, IntPtr hwndChildAfter, string? lpszClass, string? lpszWindow);

    private delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

    [DllImport("user32.dll")]
    private static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);

    [DllImport("user32.dll")]
    private static extern bool EnumChildWindows(IntPtr hWndParent, EnumWindowsProc lpEnumFunc, IntPtr lParam);

    [DllImport("user32.dll", CharSet = CharSet.Auto)]
    private static extern IntPtr SendMessageTimeout(IntPtr hWnd, uint Msg, IntPtr wParam, IntPtr lParam,
        uint fuFlags, uint uTimeout, out IntPtr lpdwResult);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool SetWindowPos(IntPtr hWnd, IntPtr hWndInsertAfter, int X, int Y, int cx, int cy, uint uFlags);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetrics(int nIndex);

    [DllImport("user32.dll")]
    private static extern bool IsWindow(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool IsWindowVisible(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern int GetClassName(IntPtr hWnd, StringBuilder lpClassName, int nMaxCount);

    private const long WS_CHILD = 0x40000000L;
    private const long WS_VISIBLE = 0x10000000L;
    private const long WS_CLIPSIBLINGS = 0x04000000L;
    private const long WS_CLIPCHILDREN = 0x02000000L;
    private const int SM_XVIRTUALSCREEN = 76;
    private const int SM_YVIRTUALSCREEN = 77;
    private const int SM_CXVIRTUALSCREEN = 78;
    private const int SM_CYVIRTUALSCREEN = 79;
    private const uint SWP_NOSIZE = 0x0001;
    private const uint SWP_NOMOVE = 0x0002;
    private const uint SWP_NOACTIVATE = 0x0010;
    private const uint SWP_SHOWWINDOW = 0x0040;
    private const int SW_HIDE = 0;
    private const int SW_SHOW = 5;

    private static IntPtr FindDesktopWorkerW()
    {
        IntPtr progman = FindWindow("Progman", null);
        if (progman != IntPtr.Zero)
            SendMessageTimeout(progman, 0x052C, IntPtr.Zero, IntPtr.Zero, 0, 1000, out _);

        IntPtr worker = IntPtr.Zero;
        EnumWindows((h, _) =>
        {
            if (FindWindowEx(h, IntPtr.Zero, "SHELLDLL_DefView", null) != IntPtr.Zero)
            {
                IntPtr next = FindWindowEx(IntPtr.Zero, h, "WorkerW", null);
                if (next != IntPtr.Zero) worker = next;
                return false;
            }
            return true;
        }, IntPtr.Zero);

        if (worker == IntPtr.Zero) worker = progman;
        return worker;
    }

    public void Dispose()
    {
        Stop();
    }
}
