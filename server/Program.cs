using System.Net;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.HttpOverrides;

var builder = WebApplication.CreateBuilder(args);
var relayAuth = builder.Configuration["CU_RELAY_AUTH"] ?? "device";
if (relayAuth is not ("device" or "account"))
    throw new InvalidOperationException("CU_RELAY_AUTH 须为 device 或 account。");
var accountRelay = relayAuth == "account";
var browserLoginKey = builder.Configuration["CU_BROWSER_LOGIN_KEY"] ?? "";
var browserLoginSite = builder.Configuration["CU_BROWSER_LOGIN_WEBSITE"] ?? "";
var browserLogin = browserLoginKey.Length >= 32;
if (browserLoginKey.Length > 0 && (!browserLogin || !accountRelay ||
    !Uri.TryCreate(browserLoginSite, UriKind.Absolute, out var site) || site.Scheme != Uri.UriSchemeHttps ||
    site.AbsolutePath != "/" || site.UserInfo.Length != 0 || site.Query.Length != 0 || site.Fragment.Length != 0))
    throw new InvalidOperationException("网页登录须配置 HTTPS 网站地址、至少 32 字符的密钥和账号联机模式。");
builder.WebHost.UseUrls(builder.Configuration["CU_HTTP_LISTEN"] ?? "http://127.0.0.1:8080");
builder.WebHost.ConfigureKestrel(options => options.Limits.MaxRequestBodySize = 64 * 1024);
builder.Services.AddHttpClient("accounts", client => client.Timeout = TimeSpan.FromSeconds(4))
    .ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler { AllowAutoRedirect = false });
builder.Services.AddHttpClient("web-login", client => client.Timeout = TimeSpan.FromSeconds(10))
    .ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler { AllowAutoRedirect = false });
builder.Services.AddHttpClient("android", client => client.Timeout = TimeSpan.FromSeconds(18));
builder.Services.AddSingleton<AndroidTrustStore>();
if (!accountRelay) builder.Services.AddHostedService(provider => provider.GetRequiredService<AndroidTrustStore>());
builder.Services.AddMemoryCache();
builder.Services.AddSingleton<AccountApi>();
builder.Services.AddSingleton<AndroidProof>();
builder.Services.AddSingleton<GameModeration>();
builder.Services.AddSingleton<Relay>();
builder.Services.AddSingleton<RoomMusic>();
builder.Services.AddHostedService(provider => provider.GetRequiredService<Relay>());
if (browserLogin)
{
    builder.Services.AddHostedService<GameModerationWatcher>();
    builder.Services.AddHostedService(provider => new RoomPresencePublisher(
        provider.GetRequiredService<Relay>(), provider.GetRequiredService<IHttpClientFactory>(),
        provider.GetRequiredService<ILogger<RoomPresencePublisher>>(), browserLoginSite, browserLoginKey));
}
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.AddPolicy("write", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress ?? IPAddress.None,
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 30, Window = TimeSpan.FromMinutes(1) }));
    options.AddPolicy("profile", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress ?? IPAddress.None,
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 120, Window = TimeSpan.FromMinutes(1) }));
    options.AddPolicy("diagnostics", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress ?? IPAddress.None,
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 120, Window = TimeSpan.FromMinutes(1) }));
    options.AddPolicy("presence", context => RateLimitPartition.GetFixedWindowLimiter(
        context.Connection.RemoteIpAddress ?? IPAddress.None,
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 180, Window = TimeSpan.FromMinutes(1) }));
});

var app = builder.Build();
if (accountRelay) app.Logger.LogInformation("联机认证模式为账号登录。");
app.Logger.LogInformation("网站登录与昵称同步 {Mode}。", browserLogin ? "已启用" : "未启用");
app.UseForwardedHeaders(new ForwardedHeadersOptions { ForwardedHeaders = ForwardedHeaders.XForwardedFor | ForwardedHeaders.XForwardedProto });
app.UseRateLimiter();
RoomMusic.Map(app);
app.MapGet("/api/status", () => Results.Ok(new { online = true, closed = false, profileSync = browserLogin }));
app.MapGet("/api/lobbies", async (HttpContext context, AccountApi accounts, Relay relay) =>
{
    // 客户端在登录前读取此接口，判断是否开放联机入口。
    context.Response.Headers.CacheControl = "no-store";
    var account = await accounts.Authenticate(context);
    var lobbies = account is null ? Array.Empty<Relay.LobbyListing>() : relay.Lobbies;
    return Results.Ok(new { closed = false, lobbies });
});
if (browserLogin)
{
    GameDiagnostics.Map(app, browserLoginSite, browserLoginKey);
    GamePresence.Map(app, browserLoginSite, browserLoginKey);
    app.MapPost("/api/browser-login/profile", async (HttpContext context, AccountApi accounts, Relay relay) =>
    {
        context.Response.Headers.CacheControl = "no-store";
        if (!context.Request.IsHttps) return Results.StatusCode(StatusCodes.Status403Forbidden);
        var account = await accounts.Authenticate(context);
        if (account is null) return Results.Unauthorized();
        var name = await accounts.RefreshName(account, context.RequestAborted);
        if (name is null) return Results.StatusCode(StatusCodes.Status503ServiceUnavailable);
        relay.UpdateName(account.Id, name);
        return Results.Ok(new { id = account.Id, username = name });
    }).RequireRateLimiting("profile");

    app.MapPost("/api/browser-login/exchange", async (HttpContext context, BrowserLoginRequest request,
        AccountApi accounts, Relay relay) =>
    {
        if (!context.Request.IsHttps) return Results.StatusCode(StatusCodes.Status403Forbidden);
        context.Response.Headers.CacheControl = "no-store";
        var result = await accounts.ExchangeBrowserLogin(request, context.RequestAborted);
        if (result is null) return Results.Unauthorized();
        if (relay.IsOnline(result.Value.Id)) return Results.Conflict();
        return Results.Json(result.Value.Session);
    }).RequireRateLimiting("write");
}
app.MapPost("/api/session-check", async (HttpContext context, AccountApi accounts, Relay relay) =>
{
    var user = await accounts.Authenticate(context);
    return user is null ? Results.Unauthorized() : Results.Ok(new { live = relay.IsOnline(user.Id), canHost = true });
});
app.MapPost("/api/attest/challenge", async (HttpContext context, AccountApi accounts, AndroidProof proof) =>
{
    var user = await accounts.Authenticate(context);
    if (user is null) return Results.Unauthorized();
    var challenge = proof.IssueChallenge(user);
    return challenge is null ? Results.StatusCode(429) : Results.Ok(new { challenge });
}).RequireRateLimiting("write");
app.MapPost("/api/attest", async (ProofRequest request, HttpContext context, AccountApi accounts, AndroidProof proof, AndroidTrustStore store, GameModeration moderation) =>
{
    var user = await accounts.Authenticate(context);
    if (user is null) return Results.Unauthorized();
    string? ticket;
    context.Response.Headers.CacheControl = "no-store";
    if (accountRelay)
    {
        var access = await moderation.CheckTicketAsync(user.WebsiteId, context.RequestAborted);
        if (access == GameAccessDecision.Blocked) return Results.StatusCode(403);
        if (access != GameAccessDecision.Allowed) return Results.StatusCode(503);
        ticket = proof.VerifyAccount(user, request.Challenge);
    }
    else
    {
        if (store.Current is not { } trust) return Results.StatusCode(503);
        ticket = proof.Verify(user, request, trust);
    }
    return ticket is null ? Results.StatusCode(403) : Results.Ok(new { ticket });
}).RequireRateLimiting("write");

if (accountRelay)
{
    app.MapPost("/api/relay-ticket", async (HttpContext context, AccountApi accounts, AndroidProof proof, Relay relay, GameModeration moderation) =>
    {
        var user = await accounts.Authenticate(context);
        if (user is null) return Results.Unauthorized();
        context.Response.Headers.CacheControl = "no-store";
        if (user.WebsiteId is not null)
        {
            var access = await moderation.CheckTicketAsync(user.WebsiteId, context.RequestAborted);
            if (access == GameAccessDecision.Blocked) return Results.StatusCode(403);
            if (access != GameAccessDecision.Allowed) return Results.StatusCode(503);
            using var deadline = CancellationTokenSource.CreateLinkedTokenSource(context.RequestAborted);
            deadline.CancelAfter(TimeSpan.FromSeconds(2));
            if (await accounts.RefreshName(user, deadline.Token) is { } name)
            {
                user = user with { Username = name };
                relay.UpdateName(user.Id, name);
            }
        }
        var ticket = proof.IssueTicket(user);
        // The Android coroutine reads this field when it completes the single HTTP request.
        return ticket is null ? Results.StatusCode(429) : Results.Ok(new { challenge = ticket });
    }).RequireRateLimiting("write");
}

foreach (string action in new[] { "auth-with-password", "auth-refresh", "records", "request-password-reset", "confirm-password-reset" })
{
    var path = "/api/collections/users/" + action;
    if (browserLogin && action != "auth-refresh") continue;
    app.MapPost(path, async (HttpContext context, AccountApi accounts) =>
    {
        if (browserLogin && await accounts.Authenticate(context) is null)
        {
            context.Response.StatusCode = StatusCodes.Status401Unauthorized;
            return;
        }
        await accounts.Forward(context);
    }).RequireRateLimiting("write");
}
app.MapMethods("/api/collections/friends/records", new[] { "GET", "POST" },
    (HttpContext context, AccountApi accounts) => accounts.Forward(context));
app.MapMethods("/api/collections/friends/records/{id:regex(^[a-z0-9]+$)}", new[] { "PATCH", "DELETE" },
    (HttpContext context, AccountApi accounts) => accounts.Forward(context));
app.MapGet("/api/cu/lookup", (HttpContext context, AccountApi accounts) => accounts.Forward(context));
app.MapGet("/api/cu/names", (HttpContext context, AccountApi accounts) => accounts.Forward(context));
app.MapGet("/reset", () => Results.Content("请联系服务器管理员重置账号密码。", "text/plain; charset=utf-8"));
app.MapGet("/admins", () => Results.Json(Array.Empty<string>()));
await app.RunAsync();
