using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;

namespace PcPilot.Server;

internal sealed class HttpServer : IDisposable
{
    private static readonly JsonSerializerOptions JsonOpts = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase
    };

    private readonly TcpListener _listener;
    private readonly PhonePresence _presence;
    private readonly AudioController _audio;
    private readonly AmdController _amd;
    private readonly CancellationTokenSource _cts = new();

    public int Port { get; }

    public HttpServer(int port, PhonePresence presence, AudioController audio, AmdController amd)
    {
        Port = port;
        _presence = presence;
        _audio = audio;
        _amd = amd;
        _listener = new TcpListener(IPAddress.Any, port);
    }

    private object AmdObject()
    {
        var s = _amd.GetState();
        return new
        {
            available = s.Available,
            running = s.Running,
            temperature = s.Temperature,
            load = s.Load,
            clock = s.Clock
        };
    }

    private object AudioObject()
    {
        var s = _audio.GetState();
        return new
        {
            available = s.Volume.HasValue || s.Muted.HasValue || s.Mic.HasValue || s.MicMuted.HasValue,
            volume = s.Volume,
            muted = s.Muted,
            mic = s.Mic,
            micMuted = s.MicMuted
        };
    }

    public void Start()
    {
        _listener.Start();
        _ = Task.Run(AcceptLoopAsync);
    }

    private async Task AcceptLoopAsync()
    {
        while (!_cts.IsCancellationRequested)
        {
            TcpClient client;
            try
            {
                client = await _listener.AcceptTcpClientAsync(_cts.Token);
            }
            catch
            {
                break;
            }
            _ = Task.Run(() => HandleAsync(client));
        }
    }

    private async Task HandleAsync(TcpClient client)
    {
        using (client)
        {
            try
            {
                using var stream = client.GetStream();
                var request = await ReadRequestAsync(stream);
                if (request == null) return;
                var (method, path, query) = request.Value;

                if (method == "OPTIONS")
                {
                    await WriteResponseAsync(stream, 204, null, Array.Empty<byte>());
                    return;
                }

                byte[] body;
                int status = 200;
                object phoneState = new { online = _presence.Online, name = _presence.Name };

                switch (path)
                {
                    case "/api/info":
                        if (query.TryGetValue("client", out var clientKind)
                            && clientKind.Equals("phone", StringComparison.OrdinalIgnoreCase))
                        {
                            query.TryGetValue("device", out var device);
                            _presence.Seen(device);
                            phoneState = new { online = _presence.Online, name = _presence.Name };
                        }
                        body = JsonSerializer.SerializeToUtf8Bytes(new
                        {
                            service = "pcpilot",
                            name = Environment.MachineName,
                            version = Program.Version,
                            port = Port,
                            os = RuntimeInformation.OSDescription,
                            addresses = NetInfo.AllAddresses(),
                            phone = phoneState
                        }, JsonOpts);
                        break;
                    case "/api/state":
                        body = JsonSerializer.SerializeToUtf8Bytes(new
                        {
                            service = "pcpilot",
                            name = Environment.MachineName,
                            version = Program.Version,
                            phone = phoneState
                        }, JsonOpts);
                        break;
                    case "/api/disconnect":
                        if (query.TryGetValue("client", out var dc)
                            && dc.Equals("phone", StringComparison.OrdinalIgnoreCase))
                        {
                            _presence.Offline();
                        }
                        body = JsonSerializer.SerializeToUtf8Bytes(new
                        {
                            ok = true,
                            phone = new { online = _presence.Online, name = _presence.Name }
                        }, JsonOpts);
                        break;
                    case "/api/audio":
                        body = JsonSerializer.SerializeToUtf8Bytes(AudioObject(), JsonOpts);
                        break;
                    case "/api/volume":
                        if (query.TryGetValue("value", out var volStr) && int.TryParse(volStr, out var volVal))
                            _audio.SetMasterVolume(volVal);
                        body = JsonSerializer.SerializeToUtf8Bytes(AudioObject(), JsonOpts);
                        break;
                    case "/api/mute":
                        if (query.TryGetValue("value", out var muteStr))
                            _audio.SetMasterMute(muteStr == "1" || muteStr.Equals("true", StringComparison.OrdinalIgnoreCase));
                        body = JsonSerializer.SerializeToUtf8Bytes(AudioObject(), JsonOpts);
                        break;
                    case "/api/mic":
                        if (query.TryGetValue("value", out var micStr) && int.TryParse(micStr, out var micVal))
                            _audio.SetMicVolume(micVal);
                        body = JsonSerializer.SerializeToUtf8Bytes(AudioObject(), JsonOpts);
                        break;
                    case "/api/micmute":
                        if (query.TryGetValue("value", out var mmStr))
                            _audio.SetMicMute(mmStr == "1" || mmStr.Equals("true", StringComparison.OrdinalIgnoreCase));
                        body = JsonSerializer.SerializeToUtf8Bytes(AudioObject(), JsonOpts);
                        break;
                    case "/api/amd":
                        body = JsonSerializer.SerializeToUtf8Bytes(AmdObject(), JsonOpts);
                        break;
                    case "/api/amd/launch":
                    {
                        bool launched = _amd.Launch();
                        var s = _amd.GetState();
                        body = JsonSerializer.SerializeToUtf8Bytes(new
                        {
                            ok = launched,
                            running = s.Running,
                            available = s.Available
                        }, JsonOpts);
                        break;
                    }
                    default:
                        status = 404;
                        body = JsonSerializer.SerializeToUtf8Bytes(new { error = "not found" }, JsonOpts);
                        break;
                }

                await WriteResponseAsync(stream, status, "application/json; charset=utf-8", body);
            }
            catch
            {
            }
        }
    }

    private static async Task<(string method, string path, Dictionary<string, string> query)?> ReadRequestAsync(NetworkStream stream)
    {
        var buffer = new byte[8192];
        var sb = new StringBuilder();
        int headerEnd = -1;
        while (headerEnd < 0)
        {
            int read = await stream.ReadAsync(buffer, 0, buffer.Length);
            if (read <= 0) return null;
            sb.Append(Encoding.ASCII.GetString(buffer, 0, read));
            headerEnd = IndexOfHeaderEnd(sb);
            if (sb.Length > 32768) return null;
        }

        string text = sb.ToString();
        string head = text.Substring(0, headerEnd);
        string[] lines = head.Split("\r\n");
        string[] first = lines[0].Split(' ');
        if (first.Length < 2) return null;

        string method = first[0].ToUpperInvariant();
        string target = first[1];
        int q = target.IndexOf('?');
        string path = q >= 0 ? target.Substring(0, q) : target;
        string queryString = q >= 0 ? target.Substring(q + 1) : "";
        return (method, path, ParseQuery(queryString));
    }

    private static Dictionary<string, string> ParseQuery(string query)
    {
        var dict = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        if (string.IsNullOrEmpty(query)) return dict;
        foreach (var pair in query.Split('&', StringSplitOptions.RemoveEmptyEntries))
        {
            int eq = pair.IndexOf('=');
            string key = eq >= 0 ? pair.Substring(0, eq) : pair;
            string val = eq >= 0 ? pair.Substring(eq + 1) : "";
            try
            {
                key = Uri.UnescapeDataString(key.Replace('+', ' '));
                val = Uri.UnescapeDataString(val.Replace('+', ' '));
            }
            catch
            {
            }
            dict[key] = val;
        }
        return dict;
    }

    private static int IndexOfHeaderEnd(StringBuilder sb)
    {
        for (int i = 0; i + 3 < sb.Length; i++)
        {
            if (sb[i] == '\r' && sb[i + 1] == '\n' && sb[i + 2] == '\r' && sb[i + 3] == '\n')
                return i;
        }
        return -1;
    }

    private static async Task WriteResponseAsync(NetworkStream stream, int status, string? contentType, byte[] body)
    {
        string reason = status switch
        {
            200 => "OK",
            204 => "No Content",
            404 => "Not Found",
            _ => "Error"
        };

        var header = new StringBuilder();
        header.Append("HTTP/1.1 ").Append(status).Append(' ').Append(reason).Append("\r\n");
        if (contentType != null) header.Append("Content-Type: ").Append(contentType).Append("\r\n");
        header.Append("Content-Length: ").Append(body.Length).Append("\r\n");
        header.Append("Access-Control-Allow-Origin: *\r\n");
        header.Append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n");
        header.Append("Access-Control-Allow-Headers: Content-Type\r\n");
        header.Append("Cache-Control: no-store\r\n");
        header.Append("Connection: close\r\n\r\n");

        byte[] headerBytes = Encoding.ASCII.GetBytes(header.ToString());
        await stream.WriteAsync(headerBytes, 0, headerBytes.Length);
        if (body.Length > 0) await stream.WriteAsync(body, 0, body.Length);
        await stream.FlushAsync();
    }

    public void Dispose()
    {
        _cts.Cancel();
        try { _listener.Stop(); } catch { }
    }
}
