using System.Drawing;
using System.Drawing.Drawing2D;
using System.Net;
using System.Net.Http;
using System.Windows.Forms;

namespace PcPilot.PhoneScreen;

internal sealed class ViewerForm : Form
{
    private readonly string _baseUrl;
    private readonly HttpClient _http = new() { Timeout = TimeSpan.FromSeconds(3) };
    private readonly ContextMenuStrip _menu;
    private readonly ToolStripMenuItem _topMostItem;
    private readonly CancellationTokenSource _cts = new();

    private Bitmap? _frame;
    private bool _hasFrame;
    private long _seq = -1;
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

        Shown += (_, _) => { _ = PollLoopAsync(); };
        FormClosed += (_, _) =>
        {
            try { _cts.Cancel(); } catch { }
            _frame?.Dispose();
            _frame = null;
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

    private void ClearFrame()
    {
        if (_hasFrame || _frame != null)
        {
            _hasFrame = false;
            var old = _frame;
            _frame = null;
            old?.Dispose();
            if (Visible) Invalidate();
        }
    }

    private async Task PollLoopAsync()
    {
        while (!_cts.IsCancellationRequested && !IsDisposed)
        {
            try
            {
                string url = _baseUrl + "/api/screen/frame" + (_seq >= 0
                    ? "?after=" + _seq + "&wait=800"
                    : "?t=" + Environment.TickCount64);
                using var resp = await _http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, _cts.Token);
                if (resp.StatusCode == HttpStatusCode.OK)
                {
                    byte[] bytes = await resp.Content.ReadAsByteArrayAsync(_cts.Token);
                    if (resp.Headers.TryGetValues("X-Screen-Seq", out var seqValues))
                    {
                        string? seqText = seqValues.FirstOrDefault();
                        if (long.TryParse(seqText, out long parsedSeq) && parsedSeq >= 0) _seq = parsedSeq;
                    }
                    if (bytes.Length > 0)
                    {
                        var bmp = await Task.Run(() =>
                        {
                            using var ms = new MemoryStream(bytes);
                            return new Bitmap(ms);
                        }, _cts.Token);
                        var old = _frame;
                        _frame = bmp;
                        old?.Dispose();
                        _hasFrame = true;
                        if (Visible) Invalidate();
                        continue;
                    }
                }
                else if (resp.StatusCode == HttpStatusCode.NoContent)
                {
                    continue;
                }
                else
                {
                    ClearFrame();
                    _status = resp.StatusCode == HttpStatusCode.NotFound
                        ? "Ожидание экрана телефона…\nЗапустите показ экрана в PcPilot на телефоне"
                        : "Сервер PcPilot ответил ошибкой " + (int)resp.StatusCode;
                    if (Visible) Invalidate();
                    await Task.Delay(200, _cts.Token);
                }
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch
            {
                ClearFrame();
                _status = "Нет связи с PcPilot Server\nПроверьте, что сервер запущен на этом ПК";
                if (Visible) Invalidate();
                try { await Task.Delay(500, _cts.Token); } catch { break; }
            }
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
