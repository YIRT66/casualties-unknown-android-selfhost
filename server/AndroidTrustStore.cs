using System.Net.Http.Json;
using System.Text.Json;

sealed record AndroidTrustSnapshot(string[] Roots, HashSet<string> Blocked, DateTimeOffset Expires);

sealed class AndroidTrustStore(IHttpClientFactory clients, IConfiguration config, ILogger<AndroidTrustStore> log)
    : BackgroundService
{
    private const string Source = "https://android.googleapis.com/attestation/";
    private static readonly TimeSpan MaximumAge = TimeSpan.FromDays(1);
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web);
    private readonly string cachePath = config["CU_ANDROID_TRUST_CACHE"] ??
        Path.Combine(AppContext.BaseDirectory, "android-trust.json");
    private AndroidTrustSnapshot? snapshot;
    private DateTime lastRead;

    internal AndroidTrustSnapshot? Current => Volatile.Read(ref snapshot) is { } value &&
        value.Expires > DateTimeOffset.UtcNow ? value : null;

    protected override async Task ExecuteAsync(CancellationToken stop)
    {
        var nextFetch = DateTimeOffset.MinValue;
        while (!stop.IsCancellationRequested)
        {
            ReadCache();
            var now = DateTimeOffset.UtcNow;
            if (now >= nextFetch && (Current is not { } active || active.Expires - now <= TimeSpan.FromHours(1)))
            {
                await Refresh(stop);
                nextFetch = DateTimeOffset.UtcNow.AddMinutes(Current is null ? 2 : 10);
            }
            await Task.Delay(TimeSpan.FromSeconds(15), stop);
        }
    }

    private void ReadCache()
    {
        try
        {
            var modified = File.GetLastWriteTimeUtc(cachePath);
            if (modified == lastRead) return;
            if (!File.Exists(cachePath)) { lastRead = modified; return; }
            var value = JsonSerializer.Deserialize<AndroidTrustSnapshot>(File.ReadAllBytes(cachePath), Json);
            lastRead = modified;
            var now = DateTimeOffset.UtcNow;
            if (value is not { Roots.Length: > 0 and <= 8, Blocked: not null } ||
                value.Expires <= now || value.Expires > now + MaximumAge)
            {
                log.LogWarning("Android 认证缓存无效或已过期。{CachePath}", cachePath);
                return;
            }
            if (Current is { } active && active.Expires >= value.Expires) return;
            Volatile.Write(ref snapshot, value with { Blocked = value.Blocked.ToHashSet(StringComparer.OrdinalIgnoreCase) });
            log.LogInformation("已加载 Android 认证缓存，有效至 {Expires:u}。", value.Expires);
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or JsonException)
        {
            log.LogWarning("Android 认证缓存读取失败。{Reason}", error.Message);
        }
    }

    private async Task Refresh(CancellationToken stop)
    {
        try
        {
            using var client = clients.CreateClient("android");
            using var roots = await client.GetAsync(Source + "root", stop);
            using var status = await client.GetAsync(Source + "status", stop);
            roots.EnsureSuccessStatusCode();
            status.EnsureSuccessStatusCode();
            var now = DateTimeOffset.UtcNow;
            var expires = new[] { Expiration(roots, now), Expiration(status, now) }.Min();
            if (expires <= now) throw new InvalidDataException("Google 返回的认证缓存已过期。");
            var certificates = await roots.Content.ReadFromJsonAsync<string[]>(cancellationToken: stop);
            using var data = await JsonDocument.ParseAsync(await status.Content.ReadAsStreamAsync(stop), cancellationToken: stop);
            if (certificates is not { Length: > 0 and <= 8 } || !data.RootElement.TryGetProperty("entries", out var entries) ||
                entries.ValueKind != JsonValueKind.Object) throw new InvalidDataException("Google 返回的认证列表格式无效。");
            var blocked = entries.EnumerateObject().Select(item => item.Name.TrimStart('0')).ToHashSet(StringComparer.OrdinalIgnoreCase);
            var value = new AndroidTrustSnapshot(certificates, blocked, expires);
            if (Current is { } active && active.Expires >= value.Expires) return;
            Volatile.Write(ref snapshot, value);
            log.LogInformation("已刷新 Android 认证缓存，有效至 {Expires:u}。", value.Expires);
            var temporary = $"{cachePath}.{Guid.NewGuid():N}.tmp";
            try
            {
                await File.WriteAllBytesAsync(temporary, JsonSerializer.SerializeToUtf8Bytes(value, Json), stop);
                File.Move(temporary, cachePath, overwrite: true);
            }
            finally { File.Delete(temporary); }
        }
        catch (Exception error) when (!stop.IsCancellationRequested &&
            error is HttpRequestException or TaskCanceledException or JsonException or InvalidDataException or IOException or UnauthorizedAccessException)
        {
            log.LogWarning("Android 认证缓存更新失败。{Reason}", error.Message);
        }
    }

    private static DateTimeOffset Expiration(HttpResponseMessage response, DateTimeOffset now)
    {
        var maxAge = response.Headers.CacheControl?.MaxAge ?? TimeSpan.Zero;
        var age = response.Headers.Age ?? TimeSpan.Zero;
        if (response.Headers.Date is { } date && now - date > age) age = now - date;
        return now + (maxAge < MaximumAge ? maxAge : MaximumAge) - age;
    }
}
