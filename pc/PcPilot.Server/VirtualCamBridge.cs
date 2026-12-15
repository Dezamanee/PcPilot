using System.Diagnostics;
using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace PcPilot.Server;

internal sealed class VirtualCamBridge
{
    private const string SceneName = "PcPilot";
    private const string InputName = "PcPilot — экран телефона";
    private const string InputKind = "browser_source";
    private const int DefaultWsPort = 4455;

    private readonly object _lock = new();
    private bool _busy;
    private volatile bool _wantCamera;
    private volatile bool _cameraOn;
    private string? _lastError;
    private string _previousScene = "";

    public bool CameraOn => _cameraOn;
    public string? LastError => _lastError;
    public event Action<string>? StatusChanged;

    private static string ConfigPath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
        "obs-studio", "plugin_config", "obs-websocket", "config.json");

    private static (int Port, string Password, bool Enabled) ReadObsConfig()
    {
        try
        {
            if (!File.Exists(ConfigPath)) return (DefaultWsPort, "", false);
            using var doc = JsonDocument.Parse(File.ReadAllText(ConfigPath));
            JsonElement root = doc.RootElement;
            bool enabled = root.TryGetProperty("server_enabled", out var e) && e.ValueKind == JsonValueKind.True;
            int port = root.TryGetProperty("server_port", out var p) && p.TryGetInt32(out int pv) ? pv : DefaultWsPort;
            string password = root.TryGetProperty("server_password", out var s) ? s.GetString() ?? "" : "";
            return (port, password, enabled);
        }
        catch
        {
            return (DefaultWsPort, "", false);
        }
    }

    private static void EnsureObsConfigEnabled()
    {
        try
        {
            if (!File.Exists(ConfigPath)) return;
            using var doc = JsonDocument.Parse(File.ReadAllText(ConfigPath));
            using var ms = new MemoryStream();
            using (var writer = new Utf8JsonWriter(ms, new JsonWriterOptions { Indented = true }))
            {
                writer.WriteStartObject();
                foreach (var prop in doc.RootElement.EnumerateObject())
                {
                    if (prop.NameEquals("server_enabled")) writer.WriteBoolean("server_enabled", true);
                    else prop.WriteTo(writer);
                }
                writer.WriteEndObject();
            }
            File.WriteAllBytes(ConfigPath, ms.ToArray());
        }
        catch
        {
        }
    }

    private static bool IsObsRunning()
    {
        try
        {
            return Process.GetProcessesByName("obs64").Length > 0;
        }
        catch
        {
            return false;
        }
    }

    private static void EnsureObsAssets()
    {
        try
        {
            string basic = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                "obs-studio", "basic");

            string profDir = Path.Combine(basic, "profiles", "PcPilot");
            string profFile = Path.Combine(profDir, "basic.ini");
            if (!File.Exists(profFile))
            {
                Directory.CreateDirectory(profDir);
                File.WriteAllText(profFile,
                    "[General]\r\nName=PcPilot\r\n\r\n[Output]\r\nMode=Simple\r\n\r\n" +
                    "[SimpleOutput]\r\nUseAdvanced=false\r\nStreamEncoder=x264\r\nRecEncoder=x264\r\nRecFormat2=mkv\r\n\r\n" +
                    "[Video]\r\nBaseCX=1920\r\nBaseCY=1080\r\nOutputCX=1920\r\nOutputCY=1080\r\nFPSType=0\r\n" +
                    "FPSCommon=30\r\nFPSInt=30\r\nFPSNum=30\r\nFPSDen=1\r\nScaleType=bicubic\r\nColorFormat=NV12\r\n" +
                    "ColorSpace=709\r\nColorRange=Partial\r\n\r\n[Audio]\r\nSampleRate=48000\r\nChannelSetup=Stereo\r\n");
            }

            string scenesDir = Path.Combine(basic, "scenes");
            string scenesFile = Path.Combine(scenesDir, "PcPilot.json");
            if (!File.Exists(scenesFile))
            {
                Directory.CreateDirectory(scenesDir);
                string json = BuildCollectionTemplate()
                    .Replace("__SCENE_UUID__", Guid.NewGuid().ToString())
                    .Replace("__SOURCE_UUID__", Guid.NewGuid().ToString())
                    .Replace("__URL__", $"http://127.0.0.1:{Program.HttpPort}/screen");
                File.WriteAllText(scenesFile, json);
            }
        }
        catch
        {
        }
    }

    private static string BuildCollectionTemplate()
    {
        return "{\n" +
               "  \"name\": \"PcPilot\",\n" +
               "  \"sources\": [\n" +
               "    {\n" +
               "      \"prev_ver\": 537001986,\n" +
               "      \"name\": \"PcPilot — экран телефона\",\n" +
               "      \"uuid\": \"__SOURCE_UUID__\",\n" +
               "      \"id\": \"browser_source\",\n" +
               "      \"versioned_id\": \"browser_source\",\n" +
               "      \"settings\": {\n" +
               "        \"is_local_file\": false,\n" +
               "        \"url\": \"__URL__\",\n" +
               "        \"width\": 1920,\n" +
               "        \"height\": 1080,\n" +
               "        \"shutdown\": false,\n" +
               "        \"restart_on_activate\": true,\n" +
               "        \"fps\": 30,\n" +
               "        \"fps_custom\": false\n" +
               "      },\n" +
               "      \"mixers\": 0, \"sync\": 0, \"flags\": 0, \"volume\": 1.0, \"balance\": 0.5,\n" +
               "      \"enabled\": true, \"muted\": false, \"hotkeys\": {},\n" +
               "      \"deinterlace_mode\": 0, \"deinterlace_field_order\": 0, \"monitoring_type\": 0, \"private_settings\": {}\n" +
               "    },\n" +
               "    {\n" +
               "      \"prev_ver\": 537001986,\n" +
               "      \"name\": \"PcPilot\",\n" +
               "      \"uuid\": \"__SCENE_UUID__\",\n" +
               "      \"id\": \"scene\",\n" +
               "      \"versioned_id\": \"scene\",\n" +
               "      \"settings\": {\n" +
               "        \"id_counter\": 1,\n" +
               "        \"custom_size\": false,\n" +
               "        \"items\": [\n" +
               "          {\n" +
               "            \"name\": \"PcPilot — экран телефона\",\n" +
               "            \"source_uuid\": \"__SOURCE_UUID__\",\n" +
               "            \"visible\": true, \"locked\": false, \"rot\": 0.0,\n" +
               "            \"scale_ref\": { \"x\": 1920.0, \"y\": 1080.0 },\n" +
               "            \"align\": 5, \"bounds_type\": 0, \"bounds_align\": 0, \"bounds_crop\": false,\n" +
               "            \"crop_left\": 0, \"crop_top\": 0, \"crop_right\": 0, \"crop_bottom\": 0,\n" +
               "            \"id\": 1, \"group_item_backup\": false,\n" +
               "            \"pos\": { \"x\": 0.0, \"y\": 0.0 },\n" +
               "            \"pos_rel\": { \"x\": -1.7777777910232544, \"y\": -1.0 },\n" +
               "            \"scale\": { \"x\": 1.0, \"y\": 1.0 },\n" +
               "            \"scale_rel\": { \"x\": 1.0, \"y\": 1.0 },\n" +
               "            \"bounds\": { \"x\": 0.0, \"y\": 0.0 },\n" +
               "            \"bounds_rel\": { \"x\": 0.0, \"y\": 0.0 },\n" +
               "            \"scale_filter\": \"disable\", \"blend_method\": \"default\", \"blend_type\": \"normal\",\n" +
               "            \"show_transition\": { \"duration\": 300 }, \"hide_transition\": { \"duration\": 300 },\n" +
               "            \"private_settings\": {}\n" +
               "          }\n" +
               "        ]\n" +
               "      },\n" +
               "      \"mixers\": 0, \"sync\": 0, \"flags\": 0, \"volume\": 1.0, \"balance\": 0.5,\n" +
               "      \"enabled\": true, \"muted\": false, \"hotkeys\": {},\n" +
               "      \"deinterlace_mode\": 0, \"deinterlace_field_order\": 0, \"monitoring_type\": 0, \"private_settings\": {}\n" +
               "    }\n" +
               "  ],\n" +
               "  \"groups\": [],\n" +
               "  \"scene_order\": [ { \"name\": \"PcPilot\" } ],\n" +
               "  \"current_scene\": \"PcPilot\",\n" +
               "  \"current_program_scene\": \"PcPilot\",\n" +
               "  \"current_transition\": \"Затухание\",\n" +
               "  \"transition_duration\": 300,\n" +
               "  \"transitions\": [],\n" +
               "  \"quick_transitions\": [],\n" +
               "  \"saved_projectors\": [],\n" +
               "  \"preview_locked\": false, \"scaling_enabled\": false, \"scaling_level\": -8,\n" +
               "  \"scaling_off_x\": 0.0, \"scaling_off_y\": 0.0,\n" +
               "  \"virtual-camera\": { \"type2\": 3 },\n" +
               "  \"modules\": {},\n" +
               "  \"resolution\": { \"x\": 1920, \"y\": 1080 },\n" +
               "  \"version\": 2\n" +
               "}\n";
    }

    private static string? FindObsExe()
    {
        var candidates = new List<string>();
        try
        {
            using var hklm = Microsoft.Win32.Registry.LocalMachine;
            foreach (var sub in new[]
                     {
                         @"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall",
                         @"SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall"
                     })
            {
                using var un = hklm.OpenSubKey(sub);
                if (un == null) continue;
                foreach (var name in un.GetSubKeyNames())
                {
                    try
                    {
                        using var k = un.OpenSubKey(name);
                        string? dn = k?.GetValue("DisplayName") as string;
                        string? loc = k?.GetValue("InstallLocation") as string;
                        if (dn != null && dn.Contains("OBS", StringComparison.OrdinalIgnoreCase)
                            && !string.IsNullOrWhiteSpace(loc))
                        {
                            candidates.Add(Path.Combine(loc, "bin", "64bit", "obs64.exe"));
                        }
                    }
                    catch
                    {
                    }
                }
            }
        }
        catch
        {
        }

        candidates.Add(@"C:\steam\steamapps\common\OBS Studio\bin\64bit\obs64.exe");
        candidates.Add(@"C:\Program Files\obs-studio\bin\64bit\obs64.exe");
        foreach (var c in candidates)
            if (File.Exists(c)) return c;
        return null;
    }

    private static void StartObs()
    {
        string? exe = FindObsExe();
        if (exe == null) return;
        try
        {
            try
            {
                string sentinel = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                    "obs-studio", ".sentinel");
                if (Directory.Exists(sentinel))
                {
                    foreach (var f in Directory.GetFiles(sentinel, "run_*"))
                    {
                        try { File.Delete(f); } catch { }
                    }
                }
            }
            catch
            {
            }

            Process.Start(new ProcessStartInfo
            {
                FileName = exe,
                WorkingDirectory = Path.GetDirectoryName(exe)!,
                Arguments = "--profile PcPilot --collection PcPilot --scene PcPilot --minimize-to-tray --disable-shutdown-check",
                UseShellExecute = false
            });
        }
        catch
        {
        }
    }

    private static string ComputeAuth(string password, string salt, string challenge)
    {
        using var sha = SHA256.Create();
        string secret = Convert.ToBase64String(sha.ComputeHash(Encoding.UTF8.GetBytes(password + salt)));
        return Convert.ToBase64String(sha.ComputeHash(Encoding.UTF8.GetBytes(secret + challenge)));
    }

    public async Task<bool> EnsureCameraAsync()
    {
        _wantCamera = true;
        lock (_lock)
        {
            if (_busy) return _cameraOn;
            _busy = true;
        }

        bool ok;
        try
        {
            ok = await EnsureCameraCoreAsync();
        }
        finally
        {
            lock (_lock) _busy = false;
        }

        if (ok && !_wantCamera)
        {
            await StopCameraAsync();
            return false;
        }
        return ok;
    }

    private async Task<bool> EnsureCameraCoreAsync()
    {
        var (port, password, _) = ReadObsConfig();
        using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(90));

        EnsureObsAssets();

        if (!IsObsRunning())
        {
            EnsureObsConfigEnabled();
            StartObs();
        }

        ObsClient? client = null;
        for (int i = 0; i < 120 && client == null; i++)
        {
            if (cts.IsCancellationRequested) break;
            client = await ObsClient.ConnectAsync(port, password, cts.Token);
            if (client == null)
            {
                try { await Task.Delay(500, cts.Token); }
                catch { break; }
            }
        }

        if (client == null)
        {
            _lastError = "Не удалось подключиться к OBS (WebSocket). Запущен ли OBS?";
            StatusChanged?.Invoke(_lastError);
            return false;
        }

        await using (client)
        {
            try
            {
                // Ждём, пока OBS загрузит сцены (сразу после старта websocket отвечает слишком рано).
                bool ready = false;
                JsonElement listData = default;
                for (int i = 0; i < 120; i++)
                {
                    var (listOk, ld) = await client.RequestAsync("GetSceneList", null, cts.Token);
                    if (listOk && ld.ValueKind == JsonValueKind.Object
                        && ld.TryGetProperty("scenes", out var scs)
                        && scs.ValueKind == JsonValueKind.Array && scs.GetArrayLength() > 0)
                    {
                        ready = true;
                        listData = ld;
                        break;
                    }
                    await Task.Delay(500, cts.Token);
                }

                if (!ready)
                {
                    _lastError = "OBS не успел загрузить сцены";
                    StatusChanged?.Invoke(_lastError);
                    return false;
                }

                bool hasScene = false;
                if (listData.TryGetProperty("currentProgramSceneName", out var cps))
                {
                    string? cur = cps.GetString();
                    if (!string.IsNullOrEmpty(cur) && cur != SceneName) _previousScene = cur!;
                }
                if (listData.TryGetProperty("scenes", out var scenes) && scenes.ValueKind == JsonValueKind.Array)
                {
                    foreach (var sc in scenes.EnumerateArray())
                    {
                        if (sc.TryGetProperty("sceneName", out var sn) && sn.GetString() == SceneName)
                        {
                            hasScene = true;
                            break;
                        }
                    }
                }
                if (!hasScene)
                    await client.RequestAsync("CreateScene", new { sceneName = SceneName }, cts.Token);

                string url = $"http://127.0.0.1:{Program.HttpPort}/screen";
                var settings = new Dictionary<string, object?>
                {
                    ["url"] = url,
                    ["width"] = 1920,
                    ["height"] = 1080,
                    ["shutdown"] = false
                };

                bool inputExists = false;
                var (ilOk, ilData) = await client.RequestAsync("GetInputList", null, cts.Token);
                if (ilOk && ilData.ValueKind == JsonValueKind.Object
                    && ilData.TryGetProperty("inputs", out var inputs) && inputs.ValueKind == JsonValueKind.Array)
                {
                    foreach (var inp in inputs.EnumerateArray())
                    {
                        if (inp.TryGetProperty("inputName", out var inm) && inm.GetString() == InputName)
                        {
                            inputExists = true;
                            break;
                        }
                    }
                }

                if (inputExists)
                {
                    await client.RequestAsync("SetInputSettings", new
                    {
                        inputName = InputName,
                        inputSettings = settings
                    }, cts.Token);
                }
                else
                {
                    await client.RequestAsync("CreateInput", new
                    {
                        inputName = InputName,
                        inputKind = InputKind,
                        sceneName = SceneName,
                        inputSettings = settings
                    }, cts.Token);
                }

                await client.RequestAsync("SetCurrentProgramScene", new { sceneName = SceneName }, cts.Token);

                bool startOk = false;
                for (int i = 0; i < 40 && !startOk; i++)
                {
                    var (stOk, stData) = await client.RequestAsync("GetVirtualCamStatus", null, cts.Token);
                    if (stOk && stData.ValueKind == JsonValueKind.Object
                        && stData.TryGetProperty("outputActive", out var oa) && oa.GetBoolean())
                    {
                        startOk = true;
                        break;
                    }
                    var (sok, _) = await client.RequestAsync("StartVirtualCam", null, cts.Token);
                    if (sok)
                    {
                        startOk = true;
                        break;
                    }
                    await Task.Delay(500, cts.Token);
                }

                _cameraOn = startOk;
                if (startOk)
                {
                    _lastError = null;
                    StatusChanged?.Invoke("Экран телефона — камера «OBS Virtual Camera» включена");
                }
                else
                {
                    _lastError = "OBS не смог включить виртуальную камеру";
                    StatusChanged?.Invoke(_lastError);
                }
                return startOk;
            }
            catch (Exception ex)
            {
                _lastError = "Ошибка OBS: " + ex.Message;
                StatusChanged?.Invoke(_lastError);
                return false;
            }
        }
    }

    public async Task StopCameraAsync()
    {
        _wantCamera = false;
        try
        {
            var (port, password, enabled) = ReadObsConfig();
            if (!enabled && !IsObsRunning())
            {
                _cameraOn = false;
                return;
            }

            using var cts = new CancellationTokenSource(TimeSpan.FromSeconds(15));
            ObsClient? client = await ObsClient.ConnectAsync(port, password, cts.Token);
            if (client == null)
            {
                _cameraOn = false;
                return;
            }

            await using (client)
            {
                await client.RequestAsync("StopVirtualCam", null, cts.Token);
                if (!string.IsNullOrEmpty(_previousScene) && _previousScene != SceneName)
                {
                    await client.RequestAsync("SetCurrentProgramScene", new { sceneName = _previousScene }, cts.Token);
                }
            }
            _previousScene = "";
            _cameraOn = false;
            StatusChanged?.Invoke("Виртуальная камера выключена");
        }
        catch
        {
            _cameraOn = false;
        }
    }

    private sealed class ObsClient : IAsyncDisposable
    {
        private readonly ClientWebSocket _ws = new();
        private int _nextId;

        public static async Task<ObsClient?> ConnectAsync(int port, string password, CancellationToken ct)
        {
            var client = new ObsClient();
            try
            {
                await client._ws.ConnectAsync(new Uri($"ws://127.0.0.1:{port}/"), ct);
                string hello = await client.ReceiveAsync(ct);
                using var doc = JsonDocument.Parse(hello);
                if (!doc.RootElement.TryGetProperty("d", out var d)) return null;

                string? auth = null;
                if (d.TryGetProperty("authentication", out var authEl) && authEl.ValueKind == JsonValueKind.Object)
                {
                    string challenge = authEl.TryGetProperty("challenge", out var ch) ? ch.GetString() ?? "" : "";
                    string salt = authEl.TryGetProperty("salt", out var sa) ? sa.GetString() ?? "" : "";
                    auth = ComputeAuth(password, salt, challenge);
                }

                var identify = new Dictionary<string, object?>
                {
                    ["rpcVersion"] = 1,
                    ["eventSubscriptions"] = 0
                };
                if (auth != null) identify["authentication"] = auth;
                await client.SendJsonAsync(new Dictionary<string, object?>
                {
                    ["op"] = 1,
                    ["d"] = identify
                }, ct);

                for (int i = 0; i < 5; i++)
                {
                    string msg = await client.ReceiveAsync(ct);
                    using var jd = JsonDocument.Parse(msg);
                    if (jd.RootElement.TryGetProperty("op", out var opEl) && opEl.GetInt32() == 2)
                        return client;
                }
                await client.DisposeAsync();
                return null;
            }
            catch
            {
                try { client._ws.Dispose(); } catch { }
                return null;
            }
        }

        private async Task SendJsonAsync(object payload, CancellationToken ct)
        {
            byte[] bytes = JsonSerializer.SerializeToUtf8Bytes(payload);
            await _ws.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, ct);
        }

        private async Task<string> ReceiveAsync(CancellationToken ct)
        {
            var buffer = new byte[65536];
            using var ms = new MemoryStream();
            WebSocketReceiveResult res;
            do
            {
                res = await _ws.ReceiveAsync(new ArraySegment<byte>(buffer), ct);
                if (res.MessageType == WebSocketMessageType.Close) throw new Exception("OBS closed connection");
                ms.Write(buffer, 0, res.Count);
            } while (!res.EndOfMessage);
            return Encoding.UTF8.GetString(ms.ToArray());
        }

        public async Task<(bool Ok, JsonElement Data)> RequestAsync(string requestType, object? requestData, CancellationToken ct)
        {
            string id = "req-" + (++_nextId);
            var payload = new Dictionary<string, object?>
            {
                ["requestType"] = requestType,
                ["requestId"] = id
            };
            if (requestData != null) payload["requestData"] = requestData;
            await SendJsonAsync(new Dictionary<string, object?>
            {
                ["op"] = 6,
                ["d"] = payload
            }, ct);

            for (int i = 0; i < 300; i++)
            {
                string msg = await ReceiveAsync(ct);
                using var doc = JsonDocument.Parse(msg);
                if (!doc.RootElement.TryGetProperty("op", out var opEl) || opEl.GetInt32() != 7) continue;
                if (!doc.RootElement.TryGetProperty("d", out var d)) continue;
                if (!d.TryGetProperty("requestId", out var rid) || rid.GetString() != id) continue;
                bool ok = d.TryGetProperty("requestStatus", out var st)
                          && st.TryGetProperty("result", out var res) && res.GetBoolean();
                JsonElement data = default;
                if (d.TryGetProperty("responseData", out var rd)) data = rd.Clone();
                return (ok, data);
            }
            return (false, default);
        }

        public async ValueTask DisposeAsync()
        {
            try
            {
                if (_ws.State == WebSocketState.Open)
                {
                    using var cts = new CancellationTokenSource(500);
                    await _ws.CloseAsync(WebSocketCloseStatus.NormalClosure, "", cts.Token);
                }
            }
            catch
            {
            }
            _ws.Dispose();
        }
    }
}
