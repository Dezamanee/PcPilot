using System.Diagnostics;
using System.Runtime.InteropServices;

namespace PcPilot.Server;

internal static class PowerController
{
    [DllImport("user32.dll")]
    private static extern bool LockWorkStation();

    public static (bool ok, string? error) Execute(string? action)
    {
        string a = (action ?? "").Trim().ToLowerInvariant();
        try
        {
            switch (a)
            {
                case "shutdown":
                    RunLater("shutdown.exe", "/s /t 0");
                    return (true, null);
                case "restart":
                    RunLater("shutdown.exe", "/r /t 0");
                    return (true, null);
                case "hibernate":
                    RunLater("shutdown.exe", "/h");
                    return (true, null);
                case "logoff":
                    RunLater("shutdown.exe", "/l");
                    return (true, null);
                case "sleep":
                    RunLater(null, "sleep");
                    return (true, null);
                case "lock":
                    return LockWorkStation() ? (true, null) : (false, "Не удалось заблокировать ПК");
                case "cancel":
                    return Run("shutdown.exe", "/a");
                default:
                    return (false, "Неизвестное действие");
            }
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    private static void RunLater(string? exe, string arg)
    {
        Task.Run(async () =>
        {
            await Task.Delay(700);
            try
            {
                if (exe == null && arg == "sleep")
                {
                    System.Windows.Forms.Application.SetSuspendState(
                        System.Windows.Forms.PowerState.Suspend, true, false);
                }
                else if (exe != null)
                {
                    Process.Start(new ProcessStartInfo(exe, arg)
                    {
                        UseShellExecute = false,
                        CreateNoWindow = true
                    });
                }
            }
            catch
            {
            }
        });
    }

    private static (bool ok, string? error) Run(string exe, string arg)
    {
        try
        {
            Process.Start(new ProcessStartInfo(exe, arg)
            {
                UseShellExecute = false,
                CreateNoWindow = true
            });
            return (true, null);
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }
}
