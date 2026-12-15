using System.Drawing;
using System.Windows.Forms;

namespace PcPilot.Server;

internal sealed class ScreenViewerForm : Form
{
    private readonly ScreenHub _hub;
    private readonly System.Windows.Forms.Timer _timer;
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

        _timer = new System.Windows.Forms.Timer { Interval = 80 };
        _timer.Tick += (_, _) =>
        {
            if (Visible) Invalidate();
        };
        _timer.Start();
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

        var (jpeg, age) = _hub.GetLatest();
        if (jpeg == null || age < 0 || age > 3000)
        {
            TextRenderer.DrawText(g, "Ожидание экрана телефона…", Font, ClientRectangle, ForeColor,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
            return;
        }

        try
        {
            using var ms = new MemoryStream(jpeg);
            using var bmp = new Bitmap(ms);
            double scale = Math.Min((double)ClientSize.Width / bmp.Width,
                (double)ClientSize.Height / bmp.Height);
            int dw = Math.Max(1, (int)(bmp.Width * scale));
            int dh = Math.Max(1, (int)(bmp.Height * scale));
            int dx = (ClientSize.Width - dw) / 2;
            int dy = (ClientSize.Height - dh) / 2;
            g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
            g.DrawImage(bmp, new Rectangle(dx, dy, dw, dh));
        }
        catch
        {
        }
    }

    public void CloseForExit()
    {
        _exiting = true;
        _timer.Stop();
        Close();
        Dispose();
    }
}
