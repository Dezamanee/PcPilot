using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

namespace PcPilot.Server;

internal sealed class PcScreenController
{
    [DllImport("user32.dll")] private static extern IntPtr GetDC(IntPtr hWnd);
    [DllImport("user32.dll")] private static extern int ReleaseDC(IntPtr hWnd, IntPtr hDC);
    [DllImport("gdi32.dll")] private static extern bool BitBlt(IntPtr hdcDest, int nXDest, int nYDest,
        int nWidth, int nHeight, IntPtr hdcSrc, int nXSrc, int nYSrc, uint dwRop);
    [DllImport("user32.dll")] private static extern int GetSystemMetrics(int nIndex);

    private const int SM_XVIRTUALSCREEN = 76;
    private const int SM_YVIRTUALSCREEN = 77;
    private const int SM_CXVIRTUALSCREEN = 78;
    private const int SM_CYVIRTUALSCREEN = 79;
    private const uint SRCCOPY = 0x00CC0020;

    private readonly object _lock = new();
    private byte[]? _last;
    private long _lastAt;
    private int _width;
    private int _height;

    public (int x, int y, int w, int h) Metrics()
    {
        return (GetSystemMetrics(SM_XVIRTUALSCREEN), GetSystemMetrics(SM_YVIRTUALSCREEN),
            GetSystemMetrics(SM_CXVIRTUALSCREEN), GetSystemMetrics(SM_CYVIRTUALSCREEN));
    }

    public (byte[]? png, int width, int height) CapturePng()
    {
        lock (_lock)
        {
            try
            {
                var (vx, vy, vw, vh) = Metrics();
                if (vw <= 0 || vh <= 0) return (null, 0, 0);
                using var src = new Bitmap(vw, vh, PixelFormat.Format32bppRgb);
                using (var g = Graphics.FromImage(src))
                {
                    IntPtr hdcSrc = GetDC(IntPtr.Zero);
                    IntPtr hdcDest = g.GetHdc();
                    try
                    {
                        BitBlt(hdcDest, 0, 0, vw, vh, hdcSrc, vx, vy, SRCCOPY);
                    }
                    finally
                    {
                        g.ReleaseHdc(hdcDest);
                        ReleaseDC(IntPtr.Zero, hdcSrc);
                    }
                }
                using var ms = new MemoryStream();
                src.Save(ms, ImageFormat.Png);
                return (ms.ToArray(), vw, vh);
            }
            catch
            {
                return (null, 0, 0);
            }
        }
    }

    public (byte[]? png, int width, int height) CaptureRegionPng(double nx1, double ny1, double nx2, double ny2)
    {
        lock (_lock)
        {
            try
            {
                var (vx, vy, vw, vh) = Metrics();
                if (vw <= 0 || vh <= 0) return (null, 0, 0);
                double x1 = Math.Clamp(Math.Min(nx1, nx2), 0, 1);
                double x2 = Math.Clamp(Math.Max(nx1, nx2), 0, 1);
                double y1 = Math.Clamp(Math.Min(ny1, ny2), 0, 1);
                double y2 = Math.Clamp(Math.Max(ny1, ny2), 0, 1);
                int left = vx + (int)Math.Round(x1 * (vw - 1));
                int top = vy + (int)Math.Round(y1 * (vh - 1));
                int right = vx + (int)Math.Round(x2 * (vw - 1));
                int bottom = vy + (int)Math.Round(y2 * (vh - 1));
                int w = Math.Max(1, right - left);
                int h = Math.Max(1, bottom - top);
                using var src = new Bitmap(vw, vh, PixelFormat.Format32bppRgb);
                using (var g = Graphics.FromImage(src))
                {
                    IntPtr hdcSrc = GetDC(IntPtr.Zero);
                    IntPtr hdcDest = g.GetHdc();
                    try
                    {
                        BitBlt(hdcDest, 0, 0, vw, vh, hdcSrc, vx, vy, SRCCOPY);
                    }
                    finally
                    {
                        g.ReleaseHdc(hdcDest);
                        ReleaseDC(IntPtr.Zero, hdcSrc);
                    }
                }
                var rect = new Rectangle(left - vx, top - vy, w, h);
                rect.Intersect(new Rectangle(0, 0, vw, vh));
                if (rect.Width <= 0 || rect.Height <= 0) return (null, 0, 0);
                using var crop = src.Clone(rect, src.PixelFormat);
                using var ms = new MemoryStream();
                crop.Save(ms, ImageFormat.Png);
                return (ms.ToArray(), crop.Width, crop.Height);
            }
            catch
            {
                return (null, 0, 0);
            }
        }
    }

    public (byte[]? jpeg, int width, int height) Capture(int maxWidth, int quality)
    {
        lock (_lock)
        {
            long now = Environment.TickCount64;
            if (_last != null && now - _lastAt < 80) return (_last, _width, _height);
            try
            {
                var (vx, vy, vw, vh) = Metrics();
                if (vw <= 0 || vh <= 0) return (_last, _width, _height);

                using var src = new Bitmap(vw, vh, PixelFormat.Format32bppRgb);
                using (var g = Graphics.FromImage(src))
                {
                    IntPtr hdcSrc = GetDC(IntPtr.Zero);
                    IntPtr hdcDest = g.GetHdc();
                    try
                    {
                        BitBlt(hdcDest, 0, 0, vw, vh, hdcSrc, vx, vy, SRCCOPY);
                    }
                    finally
                    {
                        g.ReleaseHdc(hdcDest);
                        ReleaseDC(IntPtr.Zero, hdcSrc);
                    }
                }

                int tw = Math.Min(maxWidth <= 0 ? 1100 : maxWidth, vw);
                int th = Math.Max(1, (int)Math.Round(vh * (tw / (double)vw)));
                using var small = new Bitmap(tw, th, PixelFormat.Format24bppRgb);
                using (var g2 = Graphics.FromImage(small))
                {
                    g2.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.Bilinear;
                    g2.PixelOffsetMode = System.Drawing.Drawing2D.PixelOffsetMode.HighSpeed;
                    g2.DrawImage(src, 0, 0, tw, th);
                }

                using var ms = new MemoryStream();
                ImageCodecInfo? jpeg = ImageCodecInfo.GetImageEncoders()
                    .FirstOrDefault(c => c.MimeType == "image/jpeg");
                if (jpeg == null)
                {
                    small.Save(ms, ImageFormat.Jpeg);
                }
                else
                {
                    using var ep = new EncoderParameters(1);
                    ep.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, (long)quality);
                    small.Save(ms, jpeg, ep);
                }
                _last = ms.ToArray();
                _lastAt = now;
                _width = tw;
                _height = th;
                return (_last, _width, _height);
            }
            catch
            {
                return (_last, _width, _height);
            }
        }
    }
}
