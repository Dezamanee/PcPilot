using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace PcPilot.Server;

internal sealed class ObsState
{
    public bool Connected { get; set; }
    public bool Streaming { get; set; }
    public bool Recording { get; set; }
    public bool Replay { get; set; }
    public string Scene { get; set; } = "";
    public List<string> Scenes { get; set; } = new();
    public string LastError { get; set; } = "";
}

internal sealed class ObsController : IDisposable
{
    private const int DefaultWsPort = 4455;

    private static readonly string ConfigPath = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
        "obs-studio", "plugin_config", "obs-websocket", "config.json");

    private readonly CancellationTokenSource _cts = new();
    private readonly object _lock = new();
    private ObsState _state = new();

    public ObsController()
    {
        _ = Task.Run(PollLoopAsync);
    }

    public ObsState GetState()
    {
        lock (_lock)
        {
            return new ObsState
            {
                Connected = _state.Connected,
                Streaming = _state.Streaming,
                Recording = _state.Recording,
                Replay = _state.Replay,
                Scene = _state.Scene,
                Scenes = new List<string>(_state.Scenes),
                LastError = _state.LastError
            };
        }
    }

    public object StatusObject()
    {
        var s = GetState();
        return new
        {
            connected = s.Connected,
            streaming = s.Streaming,
            recording = s.Recording,
            replay = s.Replay,
            scene = s.Scene,
            scenes = s.Scenes,
            lastError = s.LastError
        };
    }

    private static (int Port, string Password) ReadConfig()
    {
        try
        {
            if (File.Exists(ConfigPath))
            {
                using var doc = JsonDocument.Parse(File.ReadAllText(ConfigPath));
                var root = doc.RootElement;
                int port = DefaultWsPort;
                if (root.TryGetProperty("server_port", out var p) && p.TryGetInt32(out int pv)) port = pv;
                string password = root.TryGetProperty("server_password", out var s) ? s.GetString() ?? "" : "";
                return (port, password);
            }
        }
        catch
        {
        }
        return (DefaultWsPort, "");
    }

    private async Task PollLoopAsync()
    {
        while (!_cts.IsCancellationRequested)
        {
            try
            {
                await PollOnceAsync(_cts.Token);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch
            {
                lock (_lock)
                {
                    _state.Connected = false;
                    _state.LastError = "Ошибка подключения к OBS";
                }
            }
            try
            {
                await Task.Delay(1500, _cts.Token);
            }
            catch
            {
                break;
            }
        }
    }

    private static bool ReadBool(JsonElement data, string prop)
    {
        if (data.ValueKind != JsonValueKind.Object) return false;
        if (!data.TryGetProperty(prop, out var el)) return false;
        return el.ValueKind == JsonValueKind.True || (el.ValueKind == JsonValueKind.String
               && string.Equals(el.GetString(), "true", StringComparison.OrdinalIgnoreCase));
    }

    private static string? ReadString(JsonElement data, string prop)
    {
        if (data.ValueKind != JsonValueKind.Object) return null;
        if (!data.TryGetProperty(prop, out var el)) return null;
        return el.ValueKind == JsonValueKind.String ? el.GetString() : null;
    }

    private async Task PollOnceAsync(CancellationToken outer)
    {
        var (port, password) = ReadConfig();
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(outer);
        timeout.CancelAfter(3000);
        var client = await ObsClient.ConnectAsync(port, password, timeout.Token);
        if (client == null)
        {
            lock (_lock)
            {
                _state.Connected = false;
                _state.LastError = "OBS не запущен или WebSocket недоступен";
            }
            return;
        }
        await using (client)
        {
            var stream = await client.RequestAsync("GetStreamStatus", null, timeout.Token);
            var rec = await client.RequestAsync("GetRecordStatus", null, timeout.Token);
            var rep = await client.RequestAsync("GetReplayBufferStatus", null, timeout.Token);
            var cur = await client.RequestAsync("GetCurrentProgramScene", null, timeout.Token);
            var list = await client.RequestAsync("GetSceneList", null, timeout.Token);

            bool streaming = ReadBool(stream.Data, "outputActive");
            bool recording = ReadBool(rec.Data, "outputActive");
            bool replay = ReadBool(rep.Data, "outputActive");
            string scene = ReadString(cur.Data, "currentProgramSceneName")
                           ?? ReadString(cur.Data, "sceneName") ?? "";
            var scenes = new List<string>();
            if (list.Ok && list.Data.ValueKind == JsonValueKind.Object
                && list.Data.TryGetProperty("scenes", out var sc) && sc.ValueKind == JsonValueKind.Array)
            {
                foreach (var e in sc.EnumerateArray())
                {
                    if (e.ValueKind == JsonValueKind.Object && e.TryGetProperty("sceneName", out var nm))
                    {
                        string? n = nm.GetString();
                        if (!string.IsNullOrEmpty(n)) scenes.Add(n!);
                    }
                }
            }

            lock (_lock)
            {
                _state.Connected = true;
                _state.Streaming = streaming;
                _state.Recording = recording;
                _state.Replay = replay;
                _state.Scene = scene;
                _state.Scenes = scenes;
                _state.LastError = "";
            }
        }
    }

    private async Task<(bool ok, string? error)> DoRequestAsync(string requestType, object? requestData)
    {
        var (port, password) = ReadConfig();
        using var cts = new CancellationTokenSource(3500);
        ObsClient? client = null;
        try
        {
            client = await ObsClient.ConnectAsync(port, password, cts.Token);
            if (client == null) return (false, "OBS не запущен или WebSocket недоступен");
            var r = await client.RequestAsync(requestType, requestData, cts.Token);
            if (!r.Ok)
            {
                string detail = "";
                if (r.Data.ValueKind == JsonValueKind.Object) detail = "";
                return (false, "OBS отклонил запрос " + requestType + detail);
            }
            return (true, null);
        }
        catch (Exception ex)
        {
            return (false, "Ошибка OBS: " + ex.Message);
        }
        finally
        {
            if (client != null)
            {
                try { await client.DisposeAsync(); } catch { }
            }
        }
    }

    public Task<(bool ok, string? error)> StreamAsync(string action) =>
        DoRequestAsync(action == "stop" ? "StopStream" : "StartStream", null);

    public Task<(bool ok, string? error)> RecordAsync(string action) =>
        DoRequestAsync(action == "stop" ? "StopRecord" : "StartRecord", null);

    public Task<(bool ok, string? error)> ReplayAsync(string action)
    {
        switch ((action ?? "").Trim().ToLowerInvariant())
        {
            case "start": return DoRequestAsync("StartReplayBuffer", null);
            case "stop": return DoRequestAsync("StopReplayBuffer", null);
            case "save": return DoRequestAsync("SaveReplayBuffer", null);
            default: return Task.FromResult<(bool, string?)>((false, "Неизвестное действие"));
        }
    }

    public Task<(bool ok, string? error)> SceneAsync(string name)
    {
        if (string.IsNullOrWhiteSpace(name)) return Task.FromResult<(bool, string?)>((false, "Не указана сцена"));
        return DoRequestAsync("SetCurrentProgramScene", new { sceneName = name });
    }

    public void Dispose()
    {
        try { _cts.Cancel(); } catch { }
        _cts.Dispose();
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

        private static string ComputeAuth(string password, string salt, string challenge)
        {
            using var sha = SHA256.Create();
            string secret = Convert.ToBase64String(sha.ComputeHash(Encoding.UTF8.GetBytes(password + salt)));
            string auth = Convert.ToBase64String(sha.ComputeHash(Encoding.UTF8.GetBytes(secret + challenge)));
            return auth;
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
