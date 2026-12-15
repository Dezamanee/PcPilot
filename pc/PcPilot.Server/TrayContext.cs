using System.Windows.Forms;

namespace PcPilot.Server;

internal sealed class TrayContext : ApplicationContext
{
    private readonly NotifyIcon _icon;
    private readonly HttpServer _http;
    private readonly DiscoveryResponder _discovery;

    public TrayContext(HttpServer http, DiscoveryResponder discovery)
    {
        _http = http;
        _discovery = discovery;

        var menu = new ContextMenuStrip();
        menu.Items.Add(new ToolStripMenuItem("PcPilot Server — " + NetInfo.PrimaryUrl) { Enabled = false });
        menu.Items.Add(new ToolStripMenuItem("Все адреса: " + string.Join(", ", NetInfo.AllAddresses())) { Enabled = false });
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
    }

    private void ExitApp()
    {
        _icon.Visible = false;
        _icon.Dispose();
        _http.Dispose();
        _discovery.Dispose();
        ExitThread();
    }
}
