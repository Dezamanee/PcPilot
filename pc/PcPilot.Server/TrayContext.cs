using System.Windows.Forms;

namespace PcPilot.Server;

internal sealed class TrayContext : ApplicationContext
{
    private readonly NotifyIcon _icon;
    private readonly HttpServer _http;
    private readonly DiscoveryResponder _discovery;
    private readonly PhonePresence _presence;
    private readonly ToolStripMenuItem _phoneItem;
    private readonly System.Windows.Forms.Timer _timer;
    private bool _wasOnline;
    private string _lastName = "";

    public TrayContext(HttpServer http, DiscoveryResponder discovery, PhonePresence presence)
    {
        _http = http;
        _discovery = discovery;
        _presence = presence;

        var menu = new ContextMenuStrip();
        menu.Items.Add(new ToolStripMenuItem("PcPilot Server — " + NetInfo.PrimaryUrl) { Enabled = false });
        menu.Items.Add(new ToolStripMenuItem("Все адреса: " + string.Join(", ", NetInfo.AllAddresses())) { Enabled = false });

        _phoneItem = new ToolStripMenuItem("Телефон: не подключён") { Enabled = false };
        menu.Items.Add(_phoneItem);
        menu.Items.Add(new ToolStripSeparator());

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
        _timer.Tick += (_, _) => CheckPresence();
        _timer.Start();
    }

    private void CheckPresence()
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
    }

    private void ExitApp()
    {
        _timer.Stop();
        _timer.Dispose();
        _icon.Visible = false;
        _icon.Dispose();
        _http.Dispose();
        _discovery.Dispose();
        _presence.Dispose();
        ExitThread();
    }
}
