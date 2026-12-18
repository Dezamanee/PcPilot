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
    public int? MemClock { get; set; }
    public int? Voltage { get; set; }
    public int? FanRpm { get; set; }
    public int? FanPercent { get; set; }
}

internal sealed class AmdClockLevel
{
    public int Clock { get; set; }
    public int Vddc { get; set; }
    public bool Enabled { get; set; }
    public int Control { get; set; }
}

internal sealed class AmdClockInfo
{
    public int MaxClock { get; set; }
    public int Min { get; set; }
    public int Max { get; set; }
    public int Step { get; set; } = 5;
    public int Acoustic { get; set; }
    public int AcousticMin { get; set; }
    public int AcousticMax { get; set; }
    public int AcousticStep { get; set; } = 5;
    public List<AmdClockLevel> Levels { get; set; } = new();
}

internal sealed class AmdLimitInfo
{
    public int Value { get; set; }
    public int Min { get; set; }
    public int Max { get; set; }
    public int Step { get; set; }
    public int Default { get; set; }
    public int MaxTemp { get; set; }
    public int MaxTempMin { get; set; }
    public int MaxTempMax { get; set; }
}

internal sealed class AmdFanInfo
{
    public int Rpm { get; set; }
    public int Percent { get; set; }
    public int Value { get; set; }
    public int TargetTemp { get; set; }
    public int TargetTempMin { get; set; }
    public int TargetTempMax { get; set; }
    public int Min { get; set; }
    public int Max { get; set; }
    public int Step { get; set; }
    public int Default { get; set; }
    public bool Manual { get; set; }
}

internal sealed class AmdFreeSyncInfo
{
    public bool Available { get; set; }
    public bool GpuSupported { get; set; }
    public bool DisplaySupported { get; set; }
    public bool Supported => GpuSupported && DisplaySupported;
    public bool Enabled { get; set; }
    public int DisplayIndex { get; set; } = -1;
    public int MinHz { get; set; }
    public int MaxHz { get; set; }
}

internal sealed class AmdSettings
{
    public bool Ok => Error == null;
    public string? Error { get; set; }
    public bool Available { get; set; }
    public int Adapter { get; set; }
    public AmdLimitInfo Power { get; set; } = new();
    public AmdFanInfo Fan { get; set; } = new();
    public AmdClockInfo Gpu { get; set; } = new();
    public AmdClockInfo Mem { get; set; } = new();
    public AmdFreeSyncInfo FreeSync { get; set; } = new();
}

internal sealed class AmdController
{
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    private delegate IntPtr AdlMalloc(int size);

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlOdnPowerLimit
    {
        public int iMode;
        public int iTDPLimit;
        public int iMaxOperatingTemperature;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlOdnFanControl
    {
        public int iMode;
        public int iFanControlMode;
        public int iCurrentFanSpeedMode;
        public int iCurrentFanSpeed;
        public int iTargetFanSpeed;
        public int iTargetTemperature;
        public int iMinPerformanceClock;
        public int iMinFanLimit;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlOdnPerfStatus
    {
        public int iCoreClock;
        public int iMemoryClock;
        public int iDCEFClock;
        public int iGFXClock;
        public int iUVDClock;
        public int iVCEClock;
        public int iGPUActivityPercent;
        public int iCurrentCorePerformanceLevel;
        public int iCurrentMemoryPerformanceLevel;
        public int iCurrentDCEFPerformanceLevel;
        public int iCurrentGFXPerformanceLevel;
        public int iUVDPerformanceLevel;
        public int iVCEPerformanceLevel;
        public int iCurrentBusSpeed;
        public int iCurrentBusLanes;
        public int iMaximumBusLanes;
        public int iVDDC;
        public int iVDDCI;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlOdnRange
    {
        public int iMode;
        public int iMin;
        public int iMax;
        public int iStep;
        public int iDefault;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlOdnCapsX2
    {
        public int iMaximumNumberOfPerformanceLevels;
        public int iFlags;
        public AdlOdnRange sEngineClockRange;
        public AdlOdnRange sMemoryClockRange;
        public AdlOdnRange svddcRange;
        public AdlOdnRange power;
        public AdlOdnRange powerTuneTemperature;
        public AdlOdnRange fanTemperature;
        public AdlOdnRange fanSpeed;
        public AdlOdnRange minimumPerformanceClock;
        public AdlOdnRange throttleNotificaion;
        public AdlOdnRange autoSystemClock;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlFanSpeedValue
    {
        public int iSize;
        public int iSpeedType;
        public int iFanSpeed;
        public int iFlags;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct AdlFanSpeedInfo
    {
        public int iSize;
        public int iFlags;
        public int iMinPercent;
        public int iMaxPercent;
        public int iMinRPM;
        public int iMaxRPM;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Ansi)]
    private struct AdlDisplayInfo
    {
        public int iDisplayLogicalIndex;
        public int iDisplayPhysicalIndex;
        public int iDisplayLogicalAdapterIndex;
        public int iDisplayPhysicalAdapterIndex;
        public int iDisplayControllerIndex;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)]
        public string strDisplayName;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)]
        public string strDisplayManufacturerName;
        public int iDisplayType;
        public int iDisplayOutputType;
        public int iDisplayConnector;
        public int iDisplayInfoMask;
        public int iDisplayInfoValue;
    }

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Main_Control_Create(AdlMalloc callback, int enumConnectedAdapters, out IntPtr context);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_PerformanceStatus_Get(IntPtr context, int adapterIndex, ref AdlOdnPerfStatus status);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_Temperature_Get(IntPtr context, int adapterIndex, int temperatureType, out int temperature);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Overdrive5_FanSpeed_Get(IntPtr context, int adapterIndex, int thermalControllerIndex, ref AdlFanSpeedValue value);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Overdrive5_FanSpeed_Set(IntPtr context, int adapterIndex, int thermalControllerIndex, ref AdlFanSpeedValue value);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Overdrive5_FanSpeedToDefault_Set(IntPtr context, int adapterIndex, int thermalControllerIndex);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Overdrive5_FanSpeedInfo_Get(IntPtr context, int adapterIndex, int thermalControllerIndex, ref AdlFanSpeedInfo value);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_PowerLimit_Get(IntPtr context, int adapterIndex, ref AdlOdnPowerLimit limit);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_PowerLimit_Set(IntPtr context, int adapterIndex, ref AdlOdnPowerLimit limit);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_FanControl_Get(IntPtr context, int adapterIndex, ref AdlOdnFanControl fan);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_FanControl_Set(IntPtr context, int adapterIndex, ref AdlOdnFanControl fan);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_CapabilitiesX2_Get(IntPtr context, int adapterIndex, ref AdlOdnCapsX2 caps);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_SystemClocksX2_Get(IntPtr context, int adapterIndex, IntPtr levels);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_OverdriveN_MemoryClocksX2_Get(IntPtr context, int adapterIndex, IntPtr levels);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Display_DisplayInfo_Get(IntPtr context, int adapterIndex, ref int numDisplays, out IntPtr info, int forceDetect);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Display_FreeSync_Cap(IntPtr context, int adapterIndex, int displayIndex, out int caps);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Display_FreeSyncState_Get(IntPtr context, int adapterIndex, int displayIndex, out int current, out int defaultValue, out int minMicroHz, out int maxMicroHz);

    [DllImport("atiadlxx.dll", CallingConvention = CallingConvention.Cdecl)]
    private static extern int ADL2_Display_FreeSyncState_Set(IntPtr context, int adapterIndex, int displayIndex, int setting, int refreshRateInMicroHz);

    [DllImport("user32.dll")]
    private static extern bool SetForegroundWindow(IntPtr hWnd);

    [DllImport("user32.dll")]
    private static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

    [DllImport("user32.dll")]
    private static extern bool IsIconic(IntPtr hWnd);

    private const int SwRestore = 9;
    private const int SwShow = 5;
    private const int LevelSizeX2 = 16;
    private const int AdapterIndex = 0;
    private const int MaxGpuOverclockMHz = 1700;
    private const int MaxMemOverclockMHz = 2200;
    private const int ManualMode = 3;
    private const int AutoMode = 2;

    private static readonly AdlMalloc MallocCallback = size => Marshal.AllocHGlobal(size);
    private static readonly object InitLock = new();
    private static bool _initTried;
    private static IntPtr _ctx;
    private readonly object _gate = new();
    private readonly GpuLoadReader _loadReader = new();

    private static IntPtr EnsureAdl()
    {
        lock (InitLock)
        {
            if (_initTried) return _ctx;
            _initTried = true;
            try
            {
                if (ADL2_Main_Control_Create(MallocCallback, 1, out IntPtr ctx) == 0 && ctx != IntPtr.Zero)
                    _ctx = ctx;
            }
            catch
            {
                _ctx = IntPtr.Zero;
            }
            return _ctx;
        }
    }

    private static bool ReadCaps(IntPtr ctx, out AdlOdnCapsX2 caps)
    {
        caps = default;
        try
        {
            if (ADL2_OverdriveN_CapabilitiesX2_Get(ctx, AdapterIndex, ref caps) != 0) return false;
            if (caps.iMaximumNumberOfPerformanceLevels <= 0 || caps.iMaximumNumberOfPerformanceLevels > 32)
            {
                caps.iMaximumNumberOfPerformanceLevels = 8;
            }
            return true;
        }
        catch
        {
            return false;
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
        lock (_gate)
        {
            var state = new AmdState { Running = IsRadeonRunning() };
            IntPtr ctx = EnsureAdl();
            if (ctx == IntPtr.Zero) return state;

            try
            {
                var ps = new AdlOdnPerfStatus();
                if (ADL2_OverdriveN_PerformanceStatus_Get(ctx, AdapterIndex, ref ps) == 0)
                {
                    if (ps.iCoreClock > 0) state.Clock = ps.iCoreClock / 100;
                    if (ps.iMemoryClock > 0) state.MemClock = ps.iMemoryClock / 100;
                    int adlLoad = Math.Clamp(ps.iGPUActivityPercent, 0, 100);
                    int perfLoad = 0;
                    try { perfLoad = _loadReader.Read(); } catch { }
                    state.Load = Math.Max(adlLoad, perfLoad);
                    if (ps.iVDDC > 0) state.Voltage = ps.iVDDC;
                }

                try
                {
                    if (ADL2_OverdriveN_Temperature_Get(ctx, AdapterIndex, 1, out int temp) == 0 && temp > 0)
                        state.Temperature = temp / 1000;
                }
                catch
                {
                }

                try
                {
                    var fvRpm = new AdlFanSpeedValue { iSize = Marshal.SizeOf(typeof(AdlFanSpeedValue)), iSpeedType = 2 };
                    if (ADL2_Overdrive5_FanSpeed_Get(ctx, AdapterIndex, 0, ref fvRpm) == 0 && fvRpm.iFanSpeed >= 0)
                        state.FanRpm = fvRpm.iFanSpeed;
                    var fvPct = new AdlFanSpeedValue { iSize = Marshal.SizeOf(typeof(AdlFanSpeedValue)), iSpeedType = 1 };
                    if (ADL2_Overdrive5_FanSpeed_Get(ctx, AdapterIndex, 0, ref fvPct) == 0 && fvPct.iFanSpeed >= 0)
                        state.FanPercent = fvPct.iFanSpeed;
                }
                catch
                {
                }
            }
            catch
            {
            }

            state.Available = state.Temperature.HasValue || state.Load.HasValue || state.Clock.HasValue;
            return state;
        }
    }

    public AmdSettings GetSettings()
    {
        lock (_gate)
        {
            return ReadSettingsCore();
        }
    }

    public AmdSettings SetSetting(string key, int value)
    {
        lock (_gate)
        {
            string? error = ApplySetting(key, value);
            var settings = ReadSettingsCore();
            settings.Error = error;
            return settings;
        }
    }

    private AmdSettings ReadSettingsCore()
    {
        var res = new AmdSettings { Adapter = AdapterIndex };
        IntPtr ctx = EnsureAdl();
        if (ctx == IntPtr.Zero)
        {
            res.Error = "ADL недоступен";
            return res;
        }

        if (!ReadCaps(ctx, out AdlOdnCapsX2 caps))
        {
            res.Error = "OverdriveN недоступен";
            return res;
        }

        res.Available = true;

        try
        {
            var pl = new AdlOdnPowerLimit();
            if (ADL2_OverdriveN_PowerLimit_Get(ctx, AdapterIndex, ref pl) == 0)
            {
                res.Power.Value = pl.iTDPLimit;
                res.Power.MaxTemp = pl.iMaxOperatingTemperature;
            }
            res.Power.Min = caps.power.iMin;
            res.Power.Max = caps.power.iMax;
            res.Power.Step = Math.Max(1, caps.power.iStep);
            res.Power.Default = caps.power.iDefault;
            res.Power.MaxTempMin = caps.powerTuneTemperature.iMin;
            res.Power.MaxTempMax = caps.powerTuneTemperature.iMax;
        }
        catch
        {
        }

        AdlOdnFanControl fan = default;
        bool gotFan = false;
        try
        {
            gotFan = ADL2_OverdriveN_FanControl_Get(ctx, AdapterIndex, ref fan) == 0;
        }
        catch
        {
        }
        if (gotFan)
        {
            res.Fan.TargetTemp = fan.iTargetTemperature;
            res.Gpu.Acoustic = fan.iMinPerformanceClock;
        }
        res.Fan.TargetTempMin = caps.fanTemperature.iMin;
        res.Fan.TargetTempMax = caps.fanTemperature.iMax;
        res.Gpu.AcousticMin = caps.minimumPerformanceClock.iMin;
        res.Gpu.AcousticMax = caps.minimumPerformanceClock.iMax;
        res.Gpu.AcousticStep = Math.Max(1, caps.minimumPerformanceClock.iStep);
        res.Fan.Min = 0;
        res.Fan.Max = 100;
        res.Fan.Step = 1;
        res.Fan.Default = 0;

        try
        {
            var fsi = new AdlFanSpeedInfo { iSize = Marshal.SizeOf(typeof(AdlFanSpeedInfo)) };
            if (ADL2_Overdrive5_FanSpeedInfo_Get(ctx, AdapterIndex, 0, ref fsi) == 0)
            {
                if (fsi.iMinPercent > 0 && fsi.iMinPercent < 100) res.Fan.Min = fsi.iMinPercent;
                if (fsi.iMaxPercent >= res.Fan.Min) res.Fan.Max = fsi.iMaxPercent;
            }
        }
        catch
        {
        }

        try
        {
            var fvRpm = new AdlFanSpeedValue { iSize = Marshal.SizeOf(typeof(AdlFanSpeedValue)), iSpeedType = 2 };
            if (ADL2_Overdrive5_FanSpeed_Get(ctx, AdapterIndex, 0, ref fvRpm) == 0 && fvRpm.iFanSpeed >= 0)
                res.Fan.Rpm = fvRpm.iFanSpeed;
            var fvPct = new AdlFanSpeedValue { iSize = Marshal.SizeOf(typeof(AdlFanSpeedValue)), iSpeedType = 1 };
            if (ADL2_Overdrive5_FanSpeed_Get(ctx, AdapterIndex, 0, ref fvPct) == 0 && fvPct.iFanSpeed >= 0)
            {
                res.Fan.Percent = fvPct.iFanSpeed;
                res.Fan.Value = fvPct.iFanSpeed;
                res.Fan.Manual = (fvPct.iFlags & 1) != 0;
            }
        }
        catch
        {
        }

        try
        {
            if (ReadLevels(ctx, caps, false, out List<AmdClockLevel> gpuLevels))
            {
                res.Gpu.Levels = gpuLevels;
                int last = LastActiveLevel(gpuLevels);
                if (last >= 0)
                {
                    res.Gpu.MaxClock = gpuLevels[last].Clock;
                    int prev = PreviousActiveLevel(gpuLevels, last);
                    int step = Math.Max(1, caps.sEngineClockRange.iStep / 100);
                    int minAllowed = prev >= 0 ? gpuLevels[prev].Clock + step : gpuLevels[last].Clock;
                    int maxAllowed = Math.Min(caps.sEngineClockRange.iMax / 100, MaxGpuOverclockMHz);
                    if (maxAllowed < res.Gpu.MaxClock) maxAllowed = res.Gpu.MaxClock;
                    res.Gpu.Min = Math.Min(minAllowed, res.Gpu.MaxClock);
                    res.Gpu.Max = maxAllowed;
                    res.Gpu.Step = step;
                }
            }
        }
        catch
        {
        }

        try
        {
            if (ReadLevels(ctx, caps, true, out List<AmdClockLevel> memLevels))
            {
                res.Mem.Levels = memLevels;
                int last = LastActiveLevel(memLevels);
                if (last >= 0) res.Mem.MaxClock = memLevels[last].Clock;
                int memStep = Math.Max(1, caps.sMemoryClockRange.iStep / 100);
                int memMin = caps.sMemoryClockRange.iMin / 100;
                int memMax = Math.Min(caps.sMemoryClockRange.iMax / 100, MaxMemOverclockMHz);
                if (memMin <= 0 || memMin > res.Mem.MaxClock) memMin = Math.Max(0, res.Mem.MaxClock - 500);
                if (memMax < res.Mem.MaxClock) memMax = res.Mem.MaxClock;
                res.Mem.Min = memMin;
                res.Mem.Max = memMax;
                res.Mem.Step = memStep;
            }
        }
        catch
        {
        }

        try
        {
            res.FreeSync = ReadFreeSync(ctx);
        }
        catch
        {
        }

        return res;
    }

    private static int LastActiveLevel(List<AmdClockLevel> levels)
    {
        for (int i = levels.Count - 1; i >= 0; i--)
        {
            if (levels[i].Enabled && levels[i].Clock > 0) return i;
        }
        return -1;
    }

    private static int PreviousActiveLevel(List<AmdClockLevel> levels, int beforeIndex)
    {
        for (int i = beforeIndex - 1; i >= 0; i--)
        {
            if (levels[i].Enabled && levels[i].Clock > 0) return i;
        }
        return -1;
    }

    private static bool ReadLevels(IntPtr ctx, AdlOdnCapsX2 caps, bool memory, out List<AmdClockLevel> levels)
    {
        levels = new List<AmdClockLevel>();
        int n = caps.iMaximumNumberOfPerformanceLevels;
        if (n <= 0 || n > 32) n = 8;
        int size = 12 + n * LevelSizeX2;
        IntPtr buf = Marshal.AllocHGlobal(size);
        try
        {
            for (int i = 0; i < size; i++) Marshal.WriteByte(buf, i, 0);
            Marshal.WriteInt32(buf, 0, size);
            Marshal.WriteInt32(buf, 4, 0);
            Marshal.WriteInt32(buf, 8, n);
            int rc = memory
                ? ADL2_OverdriveN_MemoryClocksX2_Get(ctx, AdapterIndex, buf)
                : ADL2_OverdriveN_SystemClocksX2_Get(ctx, AdapterIndex, buf);
            if (rc != 0) return false;
            int cnt = Marshal.ReadInt32(buf, 8);
            if (cnt <= 0 || cnt > n) cnt = n;
            for (int i = 0; i < cnt; i++)
            {
                int off = 12 + i * LevelSizeX2;
                levels.Add(new AmdClockLevel
                {
                    Clock = Marshal.ReadInt32(buf, off) / 100,
                    Vddc = Marshal.ReadInt32(buf, off + 4),
                    Enabled = Marshal.ReadInt32(buf, off + 8) > 0,
                    Control = Marshal.ReadInt32(buf, off + 12)
                });
            }
            return true;
        }
        finally
        {
            Marshal.FreeHGlobal(buf);
        }
    }

    private static AmdFreeSyncInfo ReadFreeSync(IntPtr ctx)
    {
        var info = new AmdFreeSyncInfo();
        int num = 0;
        IntPtr ptr = IntPtr.Zero;
        if (ADL2_Display_DisplayInfo_Get(ctx, AdapterIndex, ref num, out ptr, 1) != 0 || ptr == IntPtr.Zero)
            return info;
        try
        {
            int sz = Marshal.SizeOf(typeof(AdlDisplayInfo));
            for (int i = 0; i < num; i++)
            {
                var di = Marshal.PtrToStructure<AdlDisplayInfo>(new IntPtr(ptr.ToInt64() + i * sz));
                if (di.iDisplayLogicalAdapterIndex != AdapterIndex) continue;
                if (string.IsNullOrEmpty(di.strDisplayName)) continue;
                info.DisplayIndex = di.iDisplayLogicalIndex;
                int capRc = ADL2_Display_FreeSync_Cap(ctx, AdapterIndex, info.DisplayIndex, out int capsBits);
                if (capRc == 0)
                {
                    info.Available = true;
                    info.GpuSupported = (capsBits & 2) != 0;
                    info.DisplaySupported = (capsBits & 4) != 0;
                }
                int rc = ADL2_Display_FreeSyncState_Get(ctx, AdapterIndex, info.DisplayIndex,
                    out int cur, out int def, out int minMicro, out int maxMicro);
                if (rc == 0)
                {
                    info.Enabled = cur != 0;
                    if (minMicro > 0) info.MinHz = (int)Math.Round(minMicro / 1000000.0);
                    if (maxMicro > 0) info.MaxHz = (int)Math.Round(maxMicro / 1000000.0);
                }
                break;
            }
        }
        finally
        {
            Marshal.FreeHGlobal(ptr);
        }
        return info;
    }

    private string? ApplySetting(string key, int value)
    {
        IntPtr ctx = EnsureAdl();
        if (ctx == IntPtr.Zero) return "ADL недоступен";
        if (!ReadCaps(ctx, out AdlOdnCapsX2 caps)) return "OverdriveN недоступен";

        switch ((key ?? "").ToLowerInvariant())
        {
            case "power":
            {
                if (value < caps.power.iMin || value > caps.power.iMax)
                    return $"Лимит мощности: допустимо {caps.power.iMin}…{caps.power.iMax} %";
                var pl = new AdlOdnPowerLimit();
                int rc = ADL2_OverdriveN_PowerLimit_Get(ctx, AdapterIndex, ref pl);
                if (rc != 0) return "Не удалось прочитать лимит мощности (код " + rc + ")";
                pl.iMode = ManualMode;
                pl.iTDPLimit = value;
                rc = ADL2_OverdriveN_PowerLimit_Set(ctx, AdapterIndex, ref pl);
                return rc == 0 ? null : "AMD отклонила установку лимита мощности (код " + rc + ")";
            }
            case "maxtemp":
            {
                if (value < caps.powerTuneTemperature.iMin || value > caps.powerTuneTemperature.iMax)
                    return $"Макс. температура: допустимо {caps.powerTuneTemperature.iMin}…{caps.powerTuneTemperature.iMax} °C";
                var pl = new AdlOdnPowerLimit();
                int rc = ADL2_OverdriveN_PowerLimit_Get(ctx, AdapterIndex, ref pl);
                if (rc != 0) return "Не удалось прочитать лимит мощности (код " + rc + ")";
                pl.iMode = ManualMode;
                pl.iMaxOperatingTemperature = value;
                rc = ADL2_OverdriveN_PowerLimit_Set(ctx, AdapterIndex, ref pl);
                return rc == 0 ? null : "AMD отклонила установку макс. температуры (код " + rc + ")";
            }
            case "fanspeed":
            {
                if (value < 0 || value > 100)
                    return "Скорость вентилятора: допустимо 0…100 %";
                var fv = new AdlFanSpeedValue
                {
                    iSize = Marshal.SizeOf(typeof(AdlFanSpeedValue)),
                    iSpeedType = 1,
                    iFanSpeed = value,
                    iFlags = 1
                };
                int rc = ADL2_Overdrive5_FanSpeed_Set(ctx, AdapterIndex, 0, ref fv);
                return rc == 0 ? null : "AMD отклонила установку скорости вентилятора (код " + rc + ")";
            }
            case "fanauto":
            {
                int rc = ADL2_Overdrive5_FanSpeedToDefault_Set(ctx, AdapterIndex, 0);
                return rc == 0 ? null : "AMD отклонила возврат вентилятора в авторежим (код " + rc + ")";
            }
            case "fantemp":
            {
                if (value < caps.fanTemperature.iMin || value > caps.fanTemperature.iMax)
                    return $"Целевая температура: допустимо {caps.fanTemperature.iMin}…{caps.fanTemperature.iMax} °C";
                var fan = new AdlOdnFanControl();
                int rc = ADL2_OverdriveN_FanControl_Get(ctx, AdapterIndex, ref fan);
                if (rc != 0) return "Не удалось прочитать настройки вентилятора (код " + rc + ")";
                fan.iMode = ManualMode;
                fan.iTargetTemperature = value;
                rc = ADL2_OverdriveN_FanControl_Set(ctx, AdapterIndex, ref fan);
                return rc == 0 ? null : "AMD отклонила установку целевой температуры (код " + rc + ")";
            }
            case "acoustic":
            {
                if (value < caps.minimumPerformanceClock.iMin || value > caps.minimumPerformanceClock.iMax)
                    return $"Акустический предел: допустимо {caps.minimumPerformanceClock.iMin}…{caps.minimumPerformanceClock.iMax} МГц";
                var fan = new AdlOdnFanControl();
                int rc = ADL2_OverdriveN_FanControl_Get(ctx, AdapterIndex, ref fan);
                if (rc != 0) return "Не удалось прочитать настройки вентилятора (код " + rc + ")";
                fan.iMode = ManualMode;
                fan.iMinPerformanceClock = value;
                rc = ADL2_OverdriveN_FanControl_Set(ctx, AdapterIndex, ref fan);
                return rc == 0 ? null : "AMD отклонила установку акустического предела (код " + rc + ")";
            }
            case "gpuclock":
            case "memclock":
                return "Изменение частот через PcPilot отключено: на этой видеокарте оно приводило к сбою видеодрайвера. Меняйте частоты в Radeon Software.";
            case "freesync":
            {
                var info = ReadFreeSync(ctx);
                if (info.DisplayIndex < 0) return "Дисплей не найден";
                if (!info.Supported) return "Монитор не поддерживает FreeSync";
                int rc = ADL2_Display_FreeSyncState_Set(ctx, AdapterIndex, info.DisplayIndex, value != 0 ? 1 : 0, 0);
                return rc == 0 ? null : "AMD отклонила переключение FreeSync (код " + rc + ")";
            }
            default:
                return "Неизвестный параметр: " + key;
        }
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
