using System.Diagnostics;
using System.Runtime.InteropServices;

namespace PcPilot.Server;

internal sealed class AmdState
{
    public bool Available { get; set; }
    public bool Running { get; set; }
    public int? Temperature { get; set; }
    public int? Load { get; set; }
    public int? Clock { get; set; }
}

internal sealed class AmdController
{
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    private delegate IntPtr AdlMalloc(int size);

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlTemperature
    {
        public int iSize;
        public int iTemperature;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlPmActivity
    {
        public int iSize;
        public int iEngineClock;
        public int iMemoryClock;
        public int iVddc;
        public int iActivity;
        public int iCurrentPerformanceLevel;
        public int iCurrentBusSpeed;
        public int iCurrentBusLanes;
        public int iMaximumBusLanes;
        public int iReserved;
    }

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL_Main_Control_Create(AdlMalloc callback, int enumConnectedAdapters);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL_Adapter_NumberOfAdapters_Get(out int numAdapters);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL_Overdrive5_Temperature_Get(int adapterIndex, int thermalControllerIndex, ref AdlTemperature temperature);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL_Overdrive5_CurrentActivity_Get(int adapterIndex, ref AdlPmActivity activity);

    [DllImport("user32.dll")]
    private static extern bool SetForegroundWindow(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

    [DllImport("user32.dll")]
    private static extern bool IsIconic(IntPtr hWnd);

    private const int SwRestore = 9;
    private const int SwShow = 5;

    private static readonly AdlMalloc MallocCallback = size => Marshal.AllocHGlobal(size);
    private static readonly object InitLock = new();
    private static bool _adlReady;

    private static bool EnsureAdl()
    {
        lock (InitLock)
        {
            if (_adlReady) return true;
            try
            {
                _adlReady = ADL_Main_Control_Create(MallocCallback, 1) == 0;
            }
            catch
            {
                _adlReady = false;
            }
            return _adlReady;
        }
    }

    private static bool IsRadeonRunning()
    {
        try
        {
            return Process.GetProcessesByName("RadeonSoftware").Length > 0;
        }
        catch
        {
            return false;
        }
    }

    public AmdState GetState()
    {
        var state = new AmdState { Running = IsRadeonRunning() };
        if (!EnsureAdl()) return state;

        try
        {
            int count = 4;
            try
            {
                if (ADL_Adapter_NumberOfAdapters_Get(out int n) == 0 && n > 0 && n < 16)
                    count = n;
            }
            catch
            {
            }

            bool gotTemp = false;
            bool gotActivity = false;
            int temp = -1;
            int load = -1;
            int clock = -1;

            for (int i = 0; i < count && (!gotTemp || !gotActivity); i++)
            {
                if (!gotTemp)
                {
                    try
                    {
                        var t = new AdlTemperature { iSize = Marshal.SizeOf(typeof(AdlTemperature)) };
                        if (ADL_Overdrive5_Temperature_Get(i, 0, ref t) == 0 && t.iTemperature > 0)
                        {
                            temp = t.iTemperature / 1000;
                            gotTemp = true;
                        }
                    }
                    catch
                    {
                    }
                }

                if (!gotActivity)
                {
                    try
                    {
                        var a = new AdlPmActivity { iSize = Marshal.SizeOf(typeof(AdlPmActivity)) };
                        if (ADL_Overdrive5_CurrentActivity_Get(i, ref a) == 0
                            && (a.iActivity > 0 || a.iEngineClock > 0))
                        {
                            load = a.iActivity;
                            clock = a.iEngineClock / 100;
                            gotActivity = true;
                        }
                    }
                    catch
                    {
                    }
                }
            }

            if (gotTemp) state.Temperature = temp;
            if (gotActivity)
            {
                state.Load = load;
                if (clock > 0) state.Clock = clock;
            }
        }
        catch
        {
        }

        state.Available = state.Temperature.HasValue || state.Load.HasValue || state.Clock.HasValue;
        return state;
    }

    public bool Launch()
    {
        try
        {
            var procs = Process.GetProcessesByName("RadeonSoftware");
            foreach (var proc in procs)
            {
                IntPtr handle = proc.MainWindowHandle;
                if (handle != IntPtr.Zero)
                {
                    if (IsIconic(handle)) ShowWindow(handle, SwRestore);
                    else ShowWindow(handle, SwShow);
                    SetForegroundWindow(handle);
                    return true;
                }
            }
        }
        catch
        {
        }

        try
        {
            const string exe = @"C:\Program Files\AMD\CNext\CNext\RadeonSoftware.exe";
            if (!System.IO.File.Exists(exe)) return false;
            Process.Start(new ProcessStartInfo
            {
                FileName = exe,
                UseShellExecute = true
            });
            return true;
        }
        catch
        {
            return false;
        }
    }
}
