using System.Windows.Forms;

namespace PcPilot.Server;

internal static class Program
{
    public const string Version = "1.21";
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
        var amd = new AmdController();
        var system = new SystemController(amd);
        var mouse = new MouseController();
        var screen = new ScreenHub();
        var vcam = new VirtualCamBridge();
        var wallpaper = new WallpaperController();
        var obs = new ObsController();
        var fps = new FpsController();
        var weather = new WeatherController();
        var dash = new DashController(system, amd, obs, audio, fps);
        var http = new HttpServer(HttpPort, presence, audio, amd, system, mouse, screen, vcam, wallpaper,
            obs, fps, weather, dash);
        http.Start();
        wallpaper.RestoreOnStart();

        var discovery = new DiscoveryResponder(DiscoveryPort, HttpPort);
        discovery.Start();

        Application.Run(new TrayContext(http, discovery, presence, screen, vcam));
    }
}
