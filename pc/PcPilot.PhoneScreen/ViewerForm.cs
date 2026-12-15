using System.Drawing;
using System.Drawing.Drawing2D;
using System.Net.Http;
using System.Windows.Forms;

namespace PcPilot.PhoneScreen;

internal sealed class ViewerForm : Form
{
    private readonly string _baseUrl;
    private readonly HttpClient _http = new() { Timeout = TimeSpan.FromSeconds(2) };
    private readonly System.Windows.Forms.Timer _timer;
    private readonly ContextMenuStrip _menu;
    private readonly ToolStripMenuItem _topMostItem;

    private Bitmap? _frame;
    private bool _busy;
    private bool _hasFrame;
    private string _status = "Подключение к PcPilot Server…";
    private bool _fullscreen;
    private FormBorderStyle _prevBorder = FormBorderStyle.Sizable;
    private FormWindowState _prevState = FormWindowState.Normal;

    public ViewerForm(string baseUrl)
    {
        _baseUrl = baseUrl.TrimEnd('/');

        Text = "PcPilot — экран телефона";
        BackColor = Color.FromArgb(10, 12, 16);
        ForeColor = Color.FromArgb(150, 180, 205);
        DoubleBuffered = true;
        KeyPreview = true;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(380, 720);
        MinimumSize = new Size(240, 320);

        _topMostItem = new ToolStripMenuItem("Поверх всех окон");
        _topMostItem.Click += (_, _) => TopMost = _topMostItem.Checked;

        _menu = new ContextMenuStrip();
        _menu.Items.Add(new ToolStripMenuItem("Во весь экран (F11)", null, (_, _) => ToggleFullscreen()));
        _menu.Items.Add(_topMostItem);
        _menu.Items.Add(new ToolStripSeparator());
        _menu.Items.Add(new ToolStripMenuItem("Выход", null, (_, _) => Close()));
        ContextMenuStrip = _menu;

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.F11) ToggleFullscreen();
            else if (e.KeyCode == Keys.Escape && _fullscreen) ToggleFullscreen();
        };
        DoubleClick += (_, _) => ToggleFullscreen();

        _timer = new System.Windows.Forms.Timer { Interval = 90 };
        _timer.Tick += async (_, _) => await PollAsync();
        _timer.Start();

        Shown += (_, _) => { try { _timer.Start(); } catch { } };
        FormClosed += (_, _) =>
        {
            _timer.Stop();
            _timer.Dispose();
            _frame?.Dispose();
            _http.Dispose();
        };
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

    private async Task PollAsync()
    {
        if (_busy) return;
        _busy = true;
        try
        {
            using var resp = await _http.GetAsync(_baseUrl + "/api/screen/frame?t=" + Environment.TickCount64,
                HttpCompletionOption.ResponseHeadersRead);
            if (resp.IsSuccessStatusCode)
            {
                byte[] bytes = await resp.Content.ReadAsByteArrayAsync();
                if (bytes.Length > 0)
                {
                    using var ms = new MemoryStream(bytes);
                    var bmp = new Bitmap(ms);
                    var old = _frame;
                    _frame = bmp;
                    old?.Dispose();
                    _hasFrame = true;
                    if (Visible) Invalidate();
                    return;
                }
            }

            if (_hasFrame)
            {
                _hasFrame = false;
                var old = _frame;
                _frame = null;
                old?.Dispose();
                Invalidate();
            }
            _status = resp.StatusCode == System.Net.HttpStatusCode.NotFound
                ? "Ожидание экрана телефона…\nЗапустите показ экрана в PcPilot на телефоне"
                : "Сервер PcPilot ответил ошибкой " + (int)resp.StatusCode;
            if (Visible) Invalidate();
        }
        catch
        {
            if (_hasFrame || _frame != null)
            {
                _hasFrame = false;
                var old = _frame;
                _frame = null;
                old?.Dispose();
            }
            _status = "Нет связи с PcPilot Server\nПроверьте, что сервер запущен на этом ПК";
            if (Visible) Invalidate();
        }
        finally
        {
            _busy = false;
        }
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        Graphics g = e.Graphics;
        g.Clear(BackColor);

        if (_frame != null)
        {
            double scale = Math.Min((double)ClientSize.Width / _frame.Width, (double)ClientSize.Height / _frame.Height);
            int dw = Math.Max(1, (int)(_frame.Width * scale));
            int dh = Math.Max(1, (int)(_frame.Height * scale));
            int dx = (ClientSize.Width - dw) / 2;
            int dy = (ClientSize.Height - dh) / 2;
            g.InterpolationMode = InterpolationMode.HighQualityBicubic;
            g.DrawImage(_frame, new Rectangle(dx, dy, dw, dh));
            return;
        }

        using var font = new Font("Segoe UI", 13f, FontStyle.Regular);
        using var brush = new SolidBrush(ForeColor);
        var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center };
        g.DrawString(_status, font, brush, new RectangleF(20, 20, ClientSize.Width - 40, ClientSize.Height - 40), sf);
    }
}
