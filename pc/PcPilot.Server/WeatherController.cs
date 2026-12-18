using System.Net.Http;
using System.Text.Json;

namespace PcPilot.Server;

internal sealed class WeatherController
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(6) };
    private readonly object _lock = new();
    private (DateTime At, object? Data)? _cache;

    public async Task<object> GetAsync(double? lat, double? lon)
    {
        if (lat is null || lon is null)
            return new { available = false, error = "Не указаны координаты" };
        lock (_lock)
        {
            if (_cache.HasValue && (DateTime.UtcNow - _cache.Value.At).TotalMinutes < 10)
                return _cache.Value.Data!;
        }
        try
        {
            string url = "https://api.open-meteo.com/v1/forecast?latitude="
                         + lat.Value.ToString("0.####", System.Globalization.CultureInfo.InvariantCulture)
                         + "&longitude="
                         + lon.Value.ToString("0.####", System.Globalization.CultureInfo.InvariantCulture)
                         + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m"
                         + "&daily=temperature_2m_max,temperature_2m_min,weather_code"
                         + "&timezone=auto&forecast_days=1";
            using var resp = await Http.GetAsync(url);
            if (!resp.IsSuccessStatusCode)
                return new { available = false, error = "open-meteo: " + (int)resp.StatusCode };
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync());
            var root = doc.RootElement;
            var cur = root.TryGetProperty("current", out var c) ? c : default;
            var daily = root.TryGetProperty("daily", out var d) ? d : default;
            double temp = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("temperature_2m", out var t1)
                ? t1.GetDouble() : double.NaN;
            int code = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("weather_code", out var w1)
                ? w1.GetInt32() : -1;
            bool isDay = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("is_day", out var dayEl)
                && dayEl.GetInt32() == 1;
            double? feels = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("apparent_temperature", out var f1)
                ? f1.GetDouble() : null;
            double? wind = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("wind_speed_10m", out var ws)
                ? ws.GetDouble() : null;
            int? humidity = cur.ValueKind == JsonValueKind.Object && cur.TryGetProperty("relative_humidity_2m", out var h1)
                ? h1.GetInt32() : null;
            double? tMax = null, tMin = null;
            if (daily.ValueKind == JsonValueKind.Object && daily.TryGetProperty("temperature_2m_max", out var dmax)
                && dmax.ValueKind == JsonValueKind.Array && dmax.GetArrayLength() > 0)
                tMax = dmax[0].GetDouble();
            if (daily.ValueKind == JsonValueKind.Object && daily.TryGetProperty("temperature_2m_min", out var dmin)
                && dmin.ValueKind == JsonValueKind.Array && dmin.GetArrayLength() > 0)
                tMin = dmin[0].GetDouble();
            string desc = Describe(code);
            object data = new
            {
                available = true,
                temp = double.IsNaN(temp) ? (double?)null : temp,
                feels = feels,
                code = code,
                desc = desc,
                icon = IconFor(code, isDay),
                wind = wind,
                humidity = humidity,
                tMin = tMin,
                tMax = tMax,
                isDay = isDay,
                updatedAt = DateTimeOffset.UtcNow.ToUnixTimeSeconds()
            };
            lock (_lock) _cache = (DateTime.UtcNow, data);
            return data;
        }
        catch (Exception ex)
        {
            return new { available = false, error = ex.Message };
        }
    }

    private static string Describe(int code)
    {
        switch (code)
        {
            case 0: return "ясно";
            case 1: return "преимущественно ясно";
            case 2: return "переменная облачность";
            case 3: return "пасмурно";
            case 45:
            case 48: return "туман";
            case 51:
            case 53:
            case 55: return "морось";
            case 56:
            case 57: return "ледяная морось";
            case 61:
            case 63:
            case 65: return "дождь";
            case 66:
            case 67: return "ледяной дождь";
            case 71:
            case 73:
            case 75: return "снег";
            case 77: return "снежная крупа";
            case 80:
            case 81:
            case 82: return "ливень";
            case 85:
            case 86: return "снегопад";
            case 95: return "гроза";
            case 96:
            case 99: return "гроза с градом";
            default: return "";
        }
    }

    private static string IconFor(int code, bool isDay)
    {
        if (code < 0) return "?";
        switch (code)
        {
            case 0: return isDay ? "☀" : "☾";
            case 1:
            case 2: return "⛅";
            case 3: return "☁";
            case 45:
            case 48: return "≈";
            case 51:
            case 53:
            case 55:
            case 61:
            case 63:
            case 65:
            case 80:
            case 81:
            case 82: return "☂";
            case 56:
            case 57:
            case 66:
            case 67: return "❄";
            case 71:
            case 73:
            case 75:
            case 77:
            case 85:
            case 86: return "❄";
            case 95:
            case 96:
            case 99: return "⚡";
            default: return "•";
        }
    }
}
