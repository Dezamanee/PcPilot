using System.Windows.Forms;

namespace PcPilot.Server;

internal sealed class TrayContext : ApplicationContext
{
    private readonly NotifyIcon _icon;
    private readonly HttpServer _http;
    private readonly DiscoveryResponder _discovery;
    private readonly PhonePresence _presence;
    private readonly ScreenHub _screen;
    private readonly ScreenViewerForm _viewer;
    private readonly ToolStripMenuItem _phoneItem;
    private readonly System.Windows.Forms.Timer _timer;
    private bool _wasOnline;
    private string _lastName = "";
    private bool _screenWasActive;

    public TrayContext(HttpServer http, DiscoveryResponder discovery, PhonePresence presence, ScreenHub screen)
    {
        _http = http;
        _discovery = discovery;
        _presence = presence;
        _screen = screen;
        _viewer = new ScreenViewerForm(screen);

        var menu = new ContextMenuStrip();
        menu.Items.Add(new ToolStripMenuItem("PcPilot Server — " + NetInfo.PrimaryUrl) { Enabled = false });
        menu.Items.Add(new ToolStripMenuItem("Все адреса: " + string.Join(", ", NetInfo.AllAddresses())) { Enabled = false });

        _phoneItem = new ToolStripMenuItem("Телефон: не подключён") { Enabled = false };
        menu.Items.Add(_phoneItem);
        menu.Items.Add(new ToolStripSeparator());

        var screenItem = new ToolStripMenuItem("Экран телефона");
        screenItem.Click += (_, _) =>
        {
            if (_viewer.Visible && _viewer.ContainsFocus) _viewer.Hide();
            else if (_viewer.Visible) _viewer.Hide();
            else ShowViewer();
        };
        menu.Items.Add(screenItem);

        var copy = new ToolStripMenuItem("Копировать адрес");
        copy.Click += (_, _) =>
        {
            try { Clipboard.SetText(NetInfo.PrimaryUrl); } catch { }
        };
        menu.Items.Add(copy);

        var exit = new ToolStripMenuItem("Выход");
        exit.Click += (_, _) => ExitApp();
        menu.Items.Add(exit);

        _icon = new NotifyIcon
        {
            Icon = SystemIcons.Application,
            Text = "PcPilot Server",
            Visible = true,
            ContextMenuStrip = menu
        };
        _icon.DoubleClick += (_, _) => MessageBox.Show(
            "PcPilot Server\nАдрес для подключения в приложении: " + NetInfo.PrimaryUrl,
            "PcPilot", MessageBoxButtons.OK, MessageBoxIcon.Information);
        _icon.ShowBalloonTip(3000, "PcPilot Server",
            "Запущен. Подключение: " + NetInfo.PrimaryUrl, ToolTipIcon.Info);

        _timer = new System.Windows.Forms.Timer { Interval = 600 };
        _timer.Tick += (_, _) => CheckState();
        _timer.Start();
    }

    private void CheckState()
    {
        bool online = _presence.Online;
        string name = _presence.Name;
        string display = string.IsNullOrWhiteSpace(name) ? "Телефон" : name;

        _phoneItem.Text = "Телефон: " + (online ? display + " — на связи" : "не подключён");

        if (online != _wasOnline)
        {
            _wasOnline = online;
            if (online)
            {
                _lastName = display;
                if (!string.IsNullOrWhiteSpace(name)) _lastName = name;
                _icon.ShowBalloonTip(4000, "PcPilot", display + " подключён", ToolTipIcon.Info);
            }
            else
            {
                string who = string.IsNullOrWhiteSpace(_lastName) ? display : _lastName;
                _icon.ShowBalloonTip(4000, "PcPilot", who + " отключён", ToolTipIcon.Warning);
            }
        }

        var (jpeg, age) = _screen.GetLatest();
        bool active = jpeg != null && age >= 0 && age < 1500;
        if (active && !_screenWasActive)
        {
            _screenWasActive = true;
            ShowViewer();
        }
        else if (!active && _screenWasActive)
        {
            _screenWasActive = false;
            if (_viewer.Visible) _viewer.Hide();
        }
    }

    private void ShowViewer()
    {
        if (!_viewer.Visible) _viewer.Show();
        if (_viewer.WindowState == FormWindowState.Minimized) _viewer.WindowState = FormWindowState.Normal;
        _viewer.BringToFront();
        _viewer.Activate();
    }

    private void ExitApp()
    {
        _timer.Stop();
        _timer.Dispose();
        try { _viewer.CloseForExit(); } catch { }
        _icon.Visible = false;
        _icon.Dispose();
        _http.Dispose();
        _discovery.Dispose();
        _presence.Dispose();
        ExitThread();
    }
}
