using System.Windows.Forms;

namespace PcPilot.PhoneScreen;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        try
        {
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
            Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
            Application.ThreadException += (_, e) => LogError(e.Exception);
            AppDomain.CurrentDomain.UnhandledException += (_, e) => LogError(e.ExceptionObject as Exception);
            Application.Run(new ViewerForm(baseUrl));
        }
        catch (Exception ex)
        {
            LogError(ex);
            try
            {
                MessageBox.Show("Не удалось запустить PcPilot — Экран телефона:\n" + ex.Message,
                    "PcPilot", MessageBoxButtons.OK, MessageBoxIcon.Error);
            }
            catch
            {
            }
        }
    }

    private static void LogError(Exception? ex)
    {
        if (ex == null) return;
        try
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PcPilot");
            Directory.CreateDirectory(dir);
            File.AppendAllText(Path.Combine(dir, "phonescreen-error.log"),
                DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + " " + ex + Environment.NewLine);
        }
        catch
        {
        }
    }
}
