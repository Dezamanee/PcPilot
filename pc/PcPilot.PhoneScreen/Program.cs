using System.Windows.Forms;

namespace PcPilot.PhoneScreen;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        using var mutex = new Mutex(true, "PcPilot.PhoneScreen.SingleInstance", out bool isNew);
        if (!isNew) return;

        string baseUrl = "http://127.0.0.1:8081";
        if (args.Length >= 1 && !string.IsNullOrWhiteSpace(args[0]))
        {
            string a = args[0].Trim();
            if (a.StartsWith("http://", StringComparison.OrdinalIgnoreCase)
                || a.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                baseUrl = a;
            else
                baseUrl = "http://" + a;
        }
        if (args.Length >= 2 && int.TryParse(args[1], out int port))
            baseUrl = "http://" + new Uri(baseUrl).Host + ":" + port;

        ApplicationConfiguration.Initialize();
        Application.Run(new ViewerForm(baseUrl));
    }
}
