using System.Drawing;
using System.Windows.Forms;

namespace PcPilot.Server;

internal sealed class ScreenViewerForm : Form
{
    private readonly ScreenHub _hub;
    private readonly System.Windows.Forms.Timer _timer;
    private Bitmap? _bmp;
    private long _lastSeq = -1;
    private bool _waiting = true;
    private bool _fullscreen;
    private bool _exiting;
    private FormBorderStyle _prevBorder = FormBorderStyle.Sizable;
    private FormWindowState _prevState = FormWindowState.Normal;

    public ScreenViewerForm(ScreenHub hub)
    {
        _hub = hub;
        Text = "PcPilot — экран телефона";
        BackColor = Color.FromArgb(10, 12, 16);
        ForeColor = Color.FromArgb(140, 160, 180);
        DoubleBuffered = true;
        KeyPreview = true;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(380, 720);
        MinimumSize = new Size(240, 320);

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape)
            {
                if (_fullscreen) ToggleFullscreen();
                else Hide();
            }
            else if (e.KeyCode == Keys.F11)
            {
                ToggleFullscreen();
            }
        };
        DoubleClick += (_, _) => ToggleFullscreen();
        FormClosing += (_, e) =>
        {
            if (!_exiting && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true;
                Hide();
            }
        };

        _timer = new System.Windows.Forms.Timer { Interval = 16 };
        _timer.Tick += (_, _) => PullFrame();
        _timer.Start();
    }

    private void PullFrame()
    {
        if (!Visible) return;
        var (jpeg, seq, age) = _hub.GetLatestFrame();
        if (jpeg == null || jpeg.Length == 0 || age < 0 || age > 3000)
        {
            if (!_waiting || _bmp != null)
            {
                _bmp?.Dispose();
                _bmp = null;
                _waiting = true;
                _lastSeq = -1;
                Invalidate();
            }
            return;
        }
        if (seq == _lastSeq) return;
        _lastSeq = seq;
        try
        {
            using var ms = new MemoryStream(jpeg);
            var bmp = new Bitmap(ms);
            var old = _bmp;
            _bmp = bmp;
            old?.Dispose();
            _waiting = false;
            Invalidate();
        }
        catch
        {
        }
    }

    private void ToggleFullscreen()
    {
        if (!_fullscreen)
        {
            _prevBorder = FormBorderStyle;
            _prevState = WindowState;
            FormBorderStyle = FormBorderStyle.None;
            WindowState = FormWindowState.Normal;
            WindowState = FormWindowState.Maximized;
            _fullscreen = true;
        }
        else
        {
            FormBorderStyle = _prevBorder;
            WindowState = _prevState;
            _fullscreen = false;
        }
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        Graphics g = e.Graphics;
        g.Clear(BackColor);

        if (_bmp == null)
        {
            TextRenderer.DrawText(g, "Ожидание экрана телефона…", Font, ClientRectangle, ForeColor,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
            return;
        }

        try
        {
            double scale = Math.Min((double)ClientSize.Width / _bmp.Width,
                (double)ClientSize.Height / _bmp.Height);
            int dw = Math.Max(1, (int)(_bmp.Width * scale));
            int dh = Math.Max(1, (int)(_bmp.Height * scale));
            int dx = (ClientSize.Width - dw) / 2;
            int dy = (ClientSize.Height - dh) / 2;
            g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
            g.DrawImage(_bmp, new Rectangle(dx, dy, dw, dh));
        }
        catch
        {
        }
    }

    public void CloseForExit()
    {
        _exiting = true;
        _timer.Stop();
        _bmp?.Dispose();
        _bmp = null;
        Close();
        Dispose();
    }
}
