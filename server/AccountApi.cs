using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Microsoft.Extensions.Caching.Memory;

sealed record GameAccount(string Id, string Username, string TokenDigest, Guid? WebsiteId = null);
sealed record BrowserLoginRequest(string RequestId, string Verifier, string? Version = null);

sealed class AccountApi(IHttpClientFactory clients, IConfiguration config, IMemoryCache profiles)
{
    private readonly Uri origin = new(config["CU_ACCOUNTS_INTERNAL"] ?? "http://127.0.0.1:8090/");
    private readonly string browserKey = config["CU_BROWSER_LOGIN_KEY"] ?? "";

    internal async Task<GameAccount?> Authenticate(HttpContext context)
    {
        var token = context.Request.Headers.Authorization.ToString();
        if (token.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)) token = token[7..];
        if (token.Length is 0 or > 4096 || token.Any(char.IsWhiteSpace)) return null;

        using var req = new HttpRequestMessage(HttpMethod.Post, new Uri(origin, "/api/collections/users/auth-refresh"));
        req.Headers.TryAddWithoutValidation("Authorization", token);
        try
        {
            using var response = await clients.CreateClient("accounts").SendAsync(req, context.RequestAborted);
            if (!response.IsSuccessStatusCode) return null;
            using var document = await JsonDocument.ParseAsync(await response.Content.ReadAsStreamAsync(context.RequestAborted),
                cancellationToken: context.RequestAborted);
            var record = document.RootElement.GetProperty("record");
            var id = record.GetProperty("id").GetString();
            var name = record.GetProperty("username").GetString();
            if (string.IsNullOrEmpty(id) || string.IsNullOrEmpty(name)) return null;
            Guid? subject = null;
            if (browserKey.Length >= 32)
            {
                subject = await BrowserSubject(id, context.RequestAborted);
                if (subject is null) return null;
            }
            return new(id, name, Digest(token), subject);
        }
        catch (Exception error) when (error is HttpRequestException or TaskCanceledException or JsonException or KeyNotFoundException)
        {
            return null;
        }
    }

    internal async Task<(string Id, JsonElement Session)?> ExchangeBrowserLogin(BrowserLoginRequest request, CancellationToken cancellation)
    {
        static bool Valid(string? value) => value is { Length: 43 } &&
            value.All(character => char.IsAsciiLetterOrDigit(character) || character is '-' or '_');
        if (!Valid(request.RequestId) || !Valid(request.Verifier)) return null;

        var website = new Uri(config["CU_BROWSER_LOGIN_WEBSITE"]!);
        using var redeem = new HttpRequestMessage(HttpMethod.Post, new Uri(website, "/api/v1/auth/game/redeem"));
        redeem.Headers.Add("X-Game-Login-Key", browserKey);
        var version = request.Version is { Length: <= 24 } reported && GamePresence.GameVersion().IsMatch(reported)
            ? reported : null;
        redeem.Content = version is null
            ? JsonContent.Create(new { request.RequestId, request.Verifier })
            : JsonContent.Create(new { request.RequestId, request.Verifier, version });
        try
        {
            using var grant = await clients.CreateClient("web-login").SendAsync(redeem, cancellation);
            if (!grant.IsSuccessStatusCode) return null;
            using var grantBody = await JsonDocument.ParseAsync(await grant.Content.ReadAsStreamAsync(cancellation),
                cancellationToken: cancellation);
            var subject = grantBody.RootElement.GetProperty("subject").GetString();
            if (!Guid.TryParseExact(subject, "D", out var userId)) return null;

            var name = ReadDisplayName(grantBody.RootElement);
            using var issue = PocketBaseRequest("/api/cu/internal/browser-login", new { subject = userId, name = name ?? "" });
            using var response = await clients.CreateClient("accounts").SendAsync(issue, cancellation);
            if (!response.IsSuccessStatusCode) return null;
            var body = await JsonNode.ParseAsync(await response.Content.ReadAsStreamAsync(cancellation),
                cancellationToken: cancellation) as JsonObject;
            if (body?["record"]?["id"]?.GetValue<string>() is not { Length: 15 } id) return null;
            // 保持 PocketBase 的内部账号名兼容旧客户端，另传游戏显示名。
            if (name is not null) body["displayName"] = name;
            return (id, JsonSerializer.SerializeToElement(body));
        }
        catch (Exception error) when (error is HttpRequestException or TaskCanceledException or JsonException
            or KeyNotFoundException or InvalidOperationException)
        {
            return null;
        }
    }

    private static string? ReadDisplayName(JsonElement profile)
    {
        if (!profile.TryGetProperty("name", out var value) || value.ValueKind != JsonValueKind.String) return null;
        var name = value.GetString()?.Trim();
        return !string.IsNullOrEmpty(name) && name.EnumerateRunes().Count() <= 32 &&
            !name.Any(c => char.IsControl(c) || c is '<' or '>') ? name : null;
    }

    private HttpRequestMessage PocketBaseRequest(string path, object payload)
    {
        var message = new HttpRequestMessage(HttpMethod.Post, new Uri(origin, path));
        message.Headers.Add("X-Game-Login-Key", browserKey);
        message.Content = JsonContent.Create(payload);
        return message;
    }

    private async Task<Guid?> BrowserSubject(string id, CancellationToken cancellation)
    {
        using var request = PocketBaseRequest("/api/cu/internal/browser-account", new { id });
        using var reply = await clients.CreateClient("accounts").SendAsync(request, cancellation);
        if (!reply.IsSuccessStatusCode) return null;
        using var json = await JsonDocument.ParseAsync(await reply.Content.ReadAsStreamAsync(cancellation),
            cancellationToken: cancellation);
        return json.RootElement.TryGetProperty("subject", out var subject) && subject.TryGetGuid(out var value)
            ? value : null;
    }

    // 只根据已认证账号的绑定关系查询。来自客户端的请求体不能选择网站账号。
    internal async Task<string?> RefreshName(GameAccount account, CancellationToken cancel)
    {
        if (account.WebsiteId is not Guid subject) return null;
        if (profiles.TryGetValue(subject, out string? cached)) return cached;
        var website = new Uri(config["CU_BROWSER_LOGIN_WEBSITE"]!);
        using var query = new HttpRequestMessage(HttpMethod.Post, new Uri(website, "/api/v1/auth/game/profile"));
        query.Headers.Add("X-Game-Login-Key", browserKey);
        query.Content = JsonContent.Create(new { subject });
        try
        {
            using var reply = await clients.CreateClient("web-login").SendAsync(query, cancel);
            if (!reply.IsSuccessStatusCode) return null;
            using var json = await JsonDocument.ParseAsync(await reply.Content.ReadAsStreamAsync(cancel),
                cancellationToken: cancel);
            var row = json.RootElement;
            if (!row.TryGetProperty("subject", out var uid) || !uid.TryGetGuid(out var returned) ||
                returned != subject || ReadDisplayName(row) is not { } name) return null;
            if (name != account.Username)
            {
                using var update = PocketBaseRequest("/api/cu/internal/browser-name", new { id = account.Id, subject, name });
                using var saved = await clients.CreateClient("accounts").SendAsync(update, cancel);
                if (!saved.IsSuccessStatusCode) return null;
            }
            profiles.Set(subject, name, TimeSpan.FromSeconds(7));
            return name;
        }
        catch (Exception error) when (error is HttpRequestException or TaskCanceledException or JsonException or InvalidOperationException)
        {
            return null;
        }
    }

    internal async Task Forward(HttpContext context)
    {
        var path = context.Request.Path + context.Request.QueryString;
        using var req = new HttpRequestMessage(new HttpMethod(context.Request.Method), new Uri(origin, path));
        if (context.Request.Headers.TryGetValue("Authorization", out var authorization))
            req.Headers.TryAddWithoutValidation("Authorization", authorization.AsEnumerable());
        if (context.Request.Method is "POST" or "PATCH")
        {
            req.Content = new StreamContent(context.Request.Body);
            if (MediaTypeHeaderValue.TryParse(context.Request.ContentType, out var type)) req.Content.Headers.ContentType = type;
        }

        try
        {
            using var response = await clients.CreateClient("accounts").SendAsync(req, HttpCompletionOption.ResponseHeadersRead,
                context.RequestAborted);
            context.Response.StatusCode = (int)response.StatusCode;
            context.Response.ContentType = response.Content.Headers.ContentType?.ToString();
            context.Response.Headers.CacheControl = "no-store";
            await response.Content.CopyToAsync(context.Response.Body, context.RequestAborted);
        }
        catch (Exception error) when (error is HttpRequestException or TaskCanceledException)
        {
            if (!context.Response.HasStarted) context.Response.StatusCode = StatusCodes.Status502BadGateway;
        }
    }

    internal static string Digest(string token) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(token)));
}
