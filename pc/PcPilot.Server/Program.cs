using System.Windows.Forms;

namespace PcPilot.Server;

internal static class Program
{
    public const string Version = "1.2";
    public const int HttpPort = 8081;
    public const int DiscoveryPort = 8082;

    [STAThread]
    private static void Main()
    {
        using var mutex = new Mutex(true, "PcPilot.Server.SingleInstance", out bool isNew);
        if (!isNew) return;

        ApplicationConfiguration.Initialize();

        var presence = new PhonePresence();
        presence.Start();

        var audio = new AudioController();
        var http = new HttpServer(HttpPort, presence, audio);
        http.Start();

        var discovery = new DiscoveryResponder(DiscoveryPort, HttpPort);
        discovery.Start();

        Application.Run(new TrayContext(http, discovery, presence));
    }
}
