using System.Drawing.Imaging;
using System.Runtime.InteropServices;
using System.Text.Json;

namespace PcPilot.Server;

internal sealed class WallpaperController : IDisposable
{
    private static readonly HashSet<string> ImageExts = new(StringComparer.OrdinalIgnoreCase)
        { ".jpg", ".jpeg", ".png", ".bmp", ".webp" };
    private static readonly HashSet<string> VideoExts = new(StringComparer.OrdinalIgnoreCase)
        { ".mp4", ".wmv", ".mov", ".m4v", ".avi" };
    private static readonly HashSet<string> GifExts = new(StringComparer.OrdinalIgnoreCase)
        { ".gif" };

    private readonly object _lock = new();
    private readonly LiveWallpaperHost _live = new();
    private readonly string _configPath;
    private WallpaperConfig _config = new();

    private sealed class WallpaperConfig
    {
        public string Mode { get; set; } = "none"; // none | static | live
        public string? File { get; set; }
        public int Fit { get; set; } = 4;
        public bool Mute { get; set; } = true;
    }

    public WallpaperController()
    {
        var dataDir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PcPilot");
        Directory.CreateDirectory(dataDir);
        _configPath = Path.Combine(dataDir, "wallpaper.json");
        try
        {
            if (File.Exists(_configPath))
            {
                var loaded = JsonSerializer.Deserialize<WallpaperConfig>(
                    File.ReadAllText(_configPath), new JsonSerializerOptions { PropertyNameCaseInsensitive = true });
                if (loaded != null && !string.IsNullOrEmpty(loaded.Mode))
                {
                    _config = loaded;
                }
            }
        }
        catch
        {
        }
    }

    public string WallpapersDir { get; } = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Pictures", "Wallpapers");

    private bool EnsureDir()
    {
        try
        {
            Directory.CreateDirectory(WallpapersDir);
            return true;
        }
        catch
        {
            return false;
        }
    }

    private string? Resolve(string? name)
    {
        if (string.IsNullOrWhiteSpace(name)) return null;
        string clean = Path.GetFileName(name);
        if (clean != name || clean == "." || clean == "..") return null;
        string full = Path.Combine(WallpapersDir, clean);
        return File.Exists(full) ? full : null;
    }

    private static string TypeOf(string name)
    {
        string ext = Path.GetExtension(name);
        if (ImageExts.Contains(ext)) return "image";
        if (GifExts.Contains(ext)) return "gif";
        if (VideoExts.Contains(ext)) return "video";
        return "other";
    }

    private void SaveConfig()
    {
        try
        {
            File.WriteAllText(_configPath, JsonSerializer.Serialize(_config,
                new JsonSerializerOptions { WriteIndented = true }));
        }
        catch
        {
        }
    }

    public object List()
    {
        EnsureDir();
        var entries = new List<object>();
        try
        {
            foreach (string f in Directory.EnumerateFiles(WallpapersDir)
                         .OrderBy(x => x, StringComparer.CurrentCultureIgnoreCase))
            {
                string name = Path.GetFileName(f);
                string type = TypeOf(name);
                if (type == "other") continue;
                long sizeKb = 0;
                try { sizeKb = new FileInfo(f).Length / 1024; } catch { }
                entries.Add(new { name, type, sizeKb });
            }
        }
        catch
        {
        }
        return new { dir = WallpapersDir, entries };
    }

    public object Status()
    {
        string current = "";
        try
        {
            current = (string?)Microsoft.Win32.Registry.GetValue(
                @"HKEY_CURRENT_USER\Control Panel\Desktop", "WallPaper", "") ?? "";
        }
        catch
        {
        }
        return new
        {
            dir = WallpapersDir,
            mode = _config.Mode,
            file = _config.File ?? "",
            fit = _config.Fit,
            mute = _config.Mute,
            liveActive = _live.Running,
            liveFile = _live.Running ? _config.File ?? "" : "",
            currentStatic = current,
            lastError = _live.LastError
        };
    }

    public (bool ok, string? error) SetStatic(string name, int fit)
    {
        string? full = Resolve(name);
        if (full == null) return (false, "Файл не найден");
        string type = TypeOf(name);
        if (type != "image" && type != "gif")
            return (false, "Это не картинка (поддерживаются JPG, PNG, BMP, WebP, GIF)");

        _live.Stop();
        var (ok, err) = ApplyDesktopWallpaper(full, fit);
        if (!ok) return (false, err);
        lock (_lock)
        {
            _config.Mode = "static";
            _config.File = name;
            _config.Fit = fit;
            SaveConfig();
        }
        return (true, null);
    }

    public (bool ok, string? error) SetLive(string name, int fit, bool mute)
    {
        string? full = Resolve(name);
        if (full == null) return (false, "Файл не найден");
        string type = TypeOf(name);
        if (type != "video" && type != "gif")
            return (false, "Это не живое видео (поддерживаются MP4, WMV, MOV, M4V, AVI, GIF)");

        bool started = _live.Start(full, fit, mute);
        if (!started) return (false, _live.LastError ?? "Не удалось запустить живые обои");
        lock (_lock)
        {
            _config.Mode = "live";
            _config.File = name;
            _config.Fit = fit;
            _config.Mute = mute;
            SaveConfig();
        }
        return (true, null);
    }

    public object StopLive()
    {
        _live.Stop();
        lock (_lock)
        {
            _config.Mode = "static";
            _config.File = null;
            SaveConfig();
        }
        return new { ok = true, liveActive = _live.Running, mode = _config.Mode };
    }

    public (bool ok, string? error) Upload(string? name, byte[] data)
    {
        if (name == null || data == null || data.Length == 0)
            return (false, "Нет данных для загрузки");
        string clean = Path.GetFileName(name);
        if (clean != name || clean == "." || clean == "..")
            return (false, "Некорректное имя файла");
        string type = TypeOf(clean);
        if (type == "other")
            return (false, "Недопустимый тип файла (картинка или видео)");
        if (!EnsureDir()) return (false, "Не удалось создать папку обоев");
        try
        {
            string full = Path.Combine(WallpapersDir, clean);
            File.WriteAllBytes(full, data);
            return (true, null);
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    public (bool ok, string? error) Delete(string name)
    {
        string? full = Resolve(name);
        if (full == null) return (false, "Файл не найден");
        lock (_lock)
        {
            if (_config.Mode == "live" && string.Equals(_config.File, name, StringComparison.OrdinalIgnoreCase))
                return (false, "Файл используется как живые обои — сначала остановите их");
            if (_config.Mode == "static" && string.Equals(_config.File, name, StringComparison.OrdinalIgnoreCase))
                return (false, "Это текущие обои — сначала установите другие");
        }
        try
        {
            File.Delete(full);
            return (true, null);
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    public byte[]? GetThumb(string name)
    {
        string? full = Resolve(name);
        if (full == null) return null;
        string type = TypeOf(name);
        if (type == "video") return null;
        try
        {
            using var img = System.Drawing.Image.FromFile(full);
            const int maxW = 480, maxH = 360;
            double scale = Math.Min(1.0, Math.Min((double)maxW / img.Width, (double)maxH / img.Height));
            int w = Math.Max(1, (int)Math.Round(img.Width * scale));
            int h = Math.Max(1, (int)Math.Round(img.Height * scale));
            using var bmp = new System.Drawing.Bitmap(w, h);
            using (var g = System.Drawing.Graphics.FromImage(bmp))
            {
                g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                g.Clear(System.Drawing.Color.Black);
                g.DrawImage(img, 0, 0, w, h);
            }
            using var ms = new MemoryStream();
            bmp.Save(ms, ImageFormat.Jpeg);
            return ms.ToArray();
        }
        catch
        {
            return null;
        }
    }

    public void RestoreOnStart()
    {
        var cfg = _config;
        if (cfg.Mode != "live" || string.IsNullOrEmpty(cfg.File)) return;
        string? full = Resolve(cfg.File);
        if (full == null) return;
        string type = TypeOf(cfg.File);
        if (type != "video" && type != "gif") return;
        _live.Start(full, cfg.Fit, cfg.Mute);
    }

    public void Dispose()
    {
        _live.Dispose();
    }

    // ---------------- установка обычных обоев через COM IDesktopWallpaper ----------------

    private enum DesktopWallpaperPosition
    {
        Center = 0,
        Tile = 1,
        Stretch = 2,
        Fit = 3,
        Fill = 4,
        Span = 5
    }

    [ComImport, Guid("B92B56A9-8B55-4E14-9A89-0199BBB6F93B"),
     InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IDesktopWallpaper
    {
        void SetWallpaper([MarshalAs(UnmanagedType.LPWStr)] string? monitorID,
            [MarshalAs(UnmanagedType.LPWStr)] string wallpaper);
        void GetWallpaper([MarshalAs(UnmanagedType.LPWStr)] string? monitorID,
            [MarshalAs(UnmanagedType.LPWStr)] out string wallpaper);
        void GetMonitorDevicePathAt(uint monitorIndex,
            [MarshalAs(UnmanagedType.LPWStr)] out string monitorID);
        void GetMonitorDevicePathCount(out uint count);
        void GetMonitorRECT([MarshalAs(UnmanagedType.LPWStr)] string? monitorID, out RECT displayRect);
        void SetBackgroundColor(uint color);
        void GetBackgroundColor(out uint color);
        void SetPosition(DesktopWallpaperPosition position);
        void GetPosition(out DesktopWallpaperPosition position);
    }

    [ComImport, Guid("C2CF3110-460E-4fc1-B9D0-8A1C0C9CC4BD")]
    private class DesktopWallpaperClass
    {
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct RECT
    {
        public int Left;
        public int Top;
        public int Right;
        public int Bottom;
    }

    private static (bool ok, string? error) ApplyDesktopWallpaper(string full, int fit)
    {
        if (fit < 0 || fit > 5) fit = 4;
        bool comOk = false;
        string? comError = null;
        var thread = new Thread(() =>
        {
            try
            {
                var dw = (IDesktopWallpaper)new DesktopWallpaperClass();
                dw.SetWallpaper(null, full);
                dw.SetPosition((DesktopWallpaperPosition)fit);
                comOk = true;
                try { Marshal.FinalReleaseComObject(dw); } catch { }
            }
            catch (Exception ex)
            {
                comError = ex.Message;
            }
        })
        {
            IsBackground = true,
            Name = "PcPilotSetWallpaper"
        };
        thread.SetApartmentState(ApartmentState.STA);
        thread.Start();
        if (thread.Join(10000) && comOk) return (true, null);

        bool spiOk = ApplyViaRegistry(full, fit);
        if (spiOk) return (true, null);
        return (false, "Не удалось установить обои: " + (comError ?? "ошибка COM"));
    }

    private static bool ApplyViaRegistry(string full, int fit)
    {
        try
        {
            // WallpaperStyle / TileWallpaper: значения параметра "Позиция изображения"
            string style;
            bool tile = false;
            switch (fit)
            {
                case 0: style = "6"; break;          // По центру
                case 1: tile = true; style = "0"; break;   // Замостить
                case 2: style = "2"; break;          // Растянуть
                case 3: style = "6"; break;          // По размеру (Fit) — 1? используем 6
                case 5: style = "22"; break;         // Через экран (Span)
                default: style = "10"; break;        // Заполнение (Fill)
            }
            Microsoft.Win32.Registry.SetValue(
                @"HKEY_CURRENT_USER\Control Panel\Desktop", "WallpaperStyle", style);
            Microsoft.Win32.Registry.SetValue(
                @"HKEY_CURRENT_USER\Control Panel\Desktop", "TileWallpaper", tile ? "1" : "0");

            return SystemParametersInfo(SPI_SETDESKWALLPAPER, 0, full,
                SPIF_UPDATEINIFILE | SPIF_SENDCHANGE);
        }
        catch
        {
            return false;
        }
    }

    private const uint SPI_SETDESKWALLPAPER = 0x0014;
    private const uint SPIF_UPDATEINIFILE = 0x01;
    private const uint SPIF_SENDCHANGE = 0x02;

    [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool SystemParametersInfo(uint uiAction, uint uiParam, string pvParam, uint fWinIni);
}