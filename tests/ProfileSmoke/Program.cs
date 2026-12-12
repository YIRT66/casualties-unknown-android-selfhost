using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Threading.RateLimiting;
using LiteNetLib;
using LiteNetLib.Utils;
using Microsoft.Extensions.Caching.Memory;
using Microsoft.Extensions.Logging.Abstractions;
using Microsoft.AspNetCore.HttpOverrides;

// 网站为本地测试桩，主服账号逻辑和 PocketBase 使用真实实现。测试数据只写入临时目录。
if (args.Length != 2) throw new ArgumentException("请传入 pocketbase.exe 路径和 server 目录");
var dir = Directory.CreateTempSubdirectory("cu-profile-");
var key = Guid.NewGuid().ToString("N");
var subject = Guid.NewGuid();
var server = Path.GetFullPath(args[1]);
using var listener = new TcpListener(IPAddress.Loopback, 0);
listener.Start();
var origin = $"127.0.0.1:{((IPEndPoint)listener.LocalEndpoint).Port}";
listener.Stop();
var options = new ProcessStartInfo(Path.GetFullPath(args[0])) {
    WorkingDirectory = dir.FullName, UseShellExecute = false, CreateNoWindow = true,
    RedirectStandardOutput = true, RedirectStandardError = true,
    ArgumentList = { "serve", "--http", origin, "--automigrate=false",
        "--dir", Path.Combine(dir.FullName, "data"), "--migrationsDir", Path.Combine(server, "pb_migrations"),
        "--hooksDir", Path.Combine(server, "pb_hooks") }
};
options.Environment["CU_BROWSER_LOGIN_KEY"] = key;
using var pb = Process.Start(options)!;
pb.BeginOutputReadLine();
pb.BeginErrorReadLine();
try
{
    var site = new Website(subject, key);
    var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?> {
        ["CU_ACCOUNTS_INTERNAL"] = "http://" + origin,
        ["CU_BROWSER_LOGIN_KEY"] = key,
        ["CU_BROWSER_LOGIN_WEBSITE"] = "https://website.invalid/"
    }).Build();
    using var cache = new MemoryCache(new MemoryCacheOptions());
    var api = new AccountApi(site, config, cache);
    using var http = new HttpClient { BaseAddress = new Uri("http://" + origin) };
    for (int i = 0; i < 60; i++)
    {
        if (pb.HasExited) throw new Exception("临时 PocketBase 启动失败");
        try { if ((await http.GetAsync("/api/health")).IsSuccessStatusCode) break; }
        catch (HttpRequestException) { }
        await Task.Delay(100);
    }
    var ctx = new DefaultHttpContext();
    if (await api.Authenticate(ctx) != null) throw new Exception("未登录请求被接受");
    var auth = await api.ExchangeBrowserLogin(new(new string('a', 43), new string('b', 43)), default)
        ?? throw new Exception("登录失败");
    if (auth.Session.GetProperty("displayName").GetString() != "旧昵称")
        throw new Exception("网页登录响应缺少中文显示名");
    ctx.Request.Headers.Authorization = "Bearer " + auth.Session.GetProperty("token").GetString();
    var before = await api.Authenticate(ctx) ?? throw new Exception("无法读取绑定关系");
    if (before.Id != auth.Id || before.Username != "旧昵称" || before.WebsiteId != subject)
        throw new Exception("初始昵称或账号错误");

    int relayPort;
    using (var probe = new UdpClient(new IPEndPoint(IPAddress.Loopback, 0)))
        relayPort = ((IPEndPoint)probe.Client.LocalEndPoint!).Port;
    config["CU_UDP_PORT"] = relayPort.ToString();
    var proof = new AndroidProof(config, NullLogger<AndroidProof>.Instance);
    using var relay = new Relay(proof, config, NullLogger<Relay>.Instance);
    await relay.StartAsync(default);
    var listenerEvents = new EventBasedNetListener();
    string? rosterName = null;
    listenerEvents.NetworkReceiveEvent += (_, reader, _, _) =>
    {
        if (reader.GetByte() == 11 && reader.GetByte() == 1 && reader.GetByte() == 1)
            rosterName = reader.GetString();
        reader.Recycle();
    };
    var player = new NetManager(listenerEvents);
    async Task WaitForRoster(string expected)
    {
        for (int i = 0; i < 300 && rosterName != expected; ++i)
        {
            player.PollEvents();
            await Task.Delay(10);
        }
        if (rosterName != expected) throw new Exception("房间名单没有刷新");
    }

    if (!player.Start()) throw new Exception("联机测试客户端无法启动");
    try
    {
        player.Connect("127.0.0.1", relayPort, Join(0, auth.Session.GetProperty("token").GetString()!, before, "", proof));
        await WaitForRoster("旧昵称");

        site.ReplyId = Guid.NewGuid();
        if (await api.RefreshName(before, default) != null) throw new Exception("不应接受其他账号的资料");
        site.ReplyId = subject;
        var newName = await api.RefreshName(before, default);
        if (newName != "棍母") throw new Exception("改名失败");
        relay.UpdateName(before.Id, newName);
        await WaitForRoster(newName);
        if (relay.Lobbies.Single().HostName != newName) throw new Exception("大厅房主昵称未更新");
        site.ReplyId = Guid.NewGuid();
        var guest = await api.ExchangeBrowserLogin(new(new string('c', 43), new string('d', 43)), default)
            ?? throw new Exception("测试房客登录失败");
        site.ReplyId = subject;
        var guestToken = guest.Session.GetProperty("token").GetString()!;
        var guestContext = new DefaultHttpContext();
        guestContext.Request.Headers.Authorization = guestToken;
        var guestAccount = await api.Authenticate(guestContext) ?? throw new Exception("测试房客账号无效");
        var room = relay.Lobbies.Single().Id;
        var web = WebApplication.CreateBuilder();
        web.Logging.ClearProviders();
        web.WebHost.UseUrls("http://127.0.0.1:0");
        web.Services.AddSingleton(relay);
        web.Services.AddSingleton(api);
        web.Services.AddSingleton<IHttpClientFactory>(site);
        web.Services.AddSingleton<RoomMusic>();
        web.Services.AddRateLimiter(options =>
        {
            options.AddPolicy("write", _ => RateLimitPartition.GetNoLimiter(0));
            options.AddPolicy("profile", _ => RateLimitPartition.GetNoLimiter(0));
            options.AddPolicy("diagnostics", _ => RateLimitPartition.GetNoLimiter(0));
            options.AddPolicy("presence", _ => RateLimitPartition.GetNoLimiter(0));
        });
        await using var app = web.Build();
        app.UseForwardedHeaders(new ForwardedHeadersOptions { ForwardedHeaders = ForwardedHeaders.XForwardedProto });
        app.UseRateLimiter();
        RoomMusic.Map(app);
        GameDiagnostics.Map(app, config["CU_BROWSER_LOGIN_WEBSITE"]!, key);
        GamePresence.Map(app, config["CU_BROWSER_LOGIN_WEBSITE"]!, key);
        await app.StartAsync();
        using var music = new HttpClient { BaseAddress = new Uri(app.Urls.Single()) };
        async Task<HttpStatusCode> SendDiagnostics(string payload, string? token, bool https = true)
        {
            using var request = new HttpRequestMessage(HttpMethod.Post, "/api/game-diagnostics")
                { Content = new StringContent(payload, Encoding.UTF8, "application/json") };
            if (https) request.Headers.Add("X-Forwarded-Proto", "https");
            if (token is not null) request.Headers.TryAddWithoutValidation("Authorization", token);
            using var response = await music.SendAsync(request);
            return response.StatusCode;
        }
        if (await SendDiagnostics("{}", null) != HttpStatusCode.Unauthorized ||
            await SendDiagnostics("{}", guestToken, false) != HttpStatusCode.Forbidden ||
            await SendDiagnostics("{", guestToken) != HttpStatusCode.BadRequest ||
            await SendDiagnostics("{\"version\":\"6.6.6\"}", guestToken) != HttpStatusCode.NoContent ||
            site.DiagnosticBatches != 1)
            throw new Exception("运行诊断的身份验证或转发错误");
        var presenceSession = Guid.NewGuid();
        async Task<HttpStatusCode> SendPresence(string? token)
        {
            using var request = new HttpRequestMessage(HttpMethod.Post, "/api/game-presence")
                { Content = JsonContent.Create(new { version = "6.6.8", session = presenceSession, seq = 1, state = "playing" }) };
            request.Headers.Add("X-Forwarded-Proto", "https");
            if (token is not null) request.Headers.TryAddWithoutValidation("Authorization", token);
            using var response = await music.SendAsync(request);
            return response.StatusCode;
        }
        if (await SendPresence(null) != HttpStatusCode.Unauthorized ||
            await SendPresence(auth.Session.GetProperty("token").GetString()) != HttpStatusCode.NoContent ||
            site.LastNetwork != "host")
            throw new Exception("玩家状态转发或主服身份校验错误");
        var path = $"/api/room-music/{room}/{new string('a', 32)}/wav";
        var wave = "RIFF\0\0\0\0WAVEfmt "u8.ToArray();
        using (var request = new HttpRequestMessage(HttpMethod.Put, path) { Content = new ByteArrayContent(wave) })
        {
            request.Headers.TryAddWithoutValidation("Authorization", ctx.Request.Headers.Authorization.ToString());
            using var response = await music.SendAsync(request);
            if (response.StatusCode != HttpStatusCode.NoContent) throw new Exception("房主上传音频失败 " + response.StatusCode);
        }
        music.DefaultRequestHeaders.TryAddWithoutValidation("Authorization", guestToken);
        using (var response = await music.GetAsync(path))
            if (response.StatusCode != HttpStatusCode.NotFound) throw new Exception("房外账号读取了房间音频");
        var second = new NetManager(new EventBasedNetListener());
        if (!second.Start()) throw new Exception("无法启动第二个测试客户端");
        try
        {
            second.Connect("127.0.0.1", relayPort, Join(1, guestToken, guestAccount, room, proof));
            for (int i = 0; i < 300 && !relay.IsInRoom(guest.Id, room); i++)
            {
                second.PollEvents();
                await Task.Delay(10);
            }
            if (!relay.IsInRoom(guest.Id, room) || !(await music.GetByteArrayAsync(path)).SequenceEqual(wave))
                throw new Exception("同房间成员无法读取完整音频");
        }
        finally { second.Stop(); }
    }
    finally
    {
        player.Stop();
        await relay.StopAsync(default);
    }
    var after = await api.Authenticate(ctx);
    if (after?.Id != auth.Id || after.Username != "棍母") throw new Exception("账号或昵称持久化错误");
    Console.WriteLine("主服测试通过。中文名同步到房间名单，同房间成员可以下载完整音频，房外账号无法读取。");
    Console.WriteLine("运行诊断只接受 HTTPS 游戏会话，使用独立写入凭证转交网站。");
}
finally
{
    if (!pb.HasExited) pb.Kill();
    await pb.WaitForExitAsync();
    pb.Dispose();
    for (int i = 0; ; i++)
    {
        try { dir.Delete(true); break; }
        catch (IOException) when (i < 10) { await Task.Delay(200); }
    }
}

static NetDataWriter Join(byte mode, string token, GameAccount account, string room, AndroidProof proof)
{
    var join = new NetDataWriter();
    join.Put("CasualtiesRelay");
    join.Put(4);
    join.Put(92);
    join.Put("4.3.5.34532.2");
    join.Put(mode);
    join.Put(token);
    join.Put(account.Username);
    join.Put("中文房间");
    join.Put((byte)2);
    join.Put(room);
    join.Put("normal");
    join.Put("");
    join.Put((byte)0);
    join.Put("");
    join.Put(0L);
    join.Put("");
    join.Put("1.1.0a");
    join.Put(proof.IssueTicket(account));
    return join;
}

sealed class Website(Guid subject, string key) : HttpMessageHandler, IHttpClientFactory
{
    private readonly Guid expected = subject;
    public Guid ReplyId { get; set; } = subject;
    public int DiagnosticBatches { get; private set; }
    public string? LastNetwork { get; private set; }
    public HttpClient CreateClient(string name) => name == "web-login" ? new HttpClient(this, false) : new HttpClient();
    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancel)
    {
        if (request.RequestUri!.AbsolutePath == "/api/v1/game-presence/heartbeat")
        {
            var writeKey = Convert.ToHexString(HMACSHA256.HashData(Encoding.UTF8.GetBytes(key),
                "cu.game-presence.v1"u8)).ToLowerInvariant();
            var body = await request.Content!.ReadFromJsonAsync<JsonElement>(cancel);
            if (request.Headers.Authorization?.ToString() != "Bearer " + writeKey ||
                body.GetProperty("userId").GetGuid() != expected ||
                body.GetProperty("version").GetString() != "6.6.8")
                throw new Exception("网站收到未绑定账号的玩家状态");
            LastNetwork = body.GetProperty("network").GetString();
            return new HttpResponseMessage(HttpStatusCode.NoContent);
        }
        if (request.RequestUri!.AbsolutePath == "/api/v1/game-diagnostics/ingest")
        {
            var writeKey = Convert.ToHexString(HMACSHA256.HashData(Encoding.UTF8.GetBytes(key),
                "cu.game-diagnostics.ingest.v1"u8)).ToLowerInvariant();
            if (request.Headers.Authorization?.ToString() != "Bearer " + writeKey ||
                request.Headers.Contains("X-Game-Login-Key") ||
                (await request.Content!.ReadFromJsonAsync<JsonElement>(cancel)).GetProperty("version").GetString() != "6.6.6")
                throw new Exception("网站收到错误的运行诊断数据");
            DiagnosticBatches++;
            return new HttpResponseMessage(HttpStatusCode.NoContent);
        }
        if (request.Headers.GetValues("X-Game-Login-Key").Single() != key) throw new Exception("主服认证失败");
        var profile = request.RequestUri!.AbsolutePath == "/api/v1/auth/game/profile";
        if (profile && (await request.Content!.ReadFromJsonAsync<JsonElement>(cancel)).GetProperty("subject").GetGuid() != expected)
            throw new Exception("网站账号错误");
        return new HttpResponseMessage(HttpStatusCode.OK) {
            Content = JsonContent.Create(new { subject = ReplyId, name = profile ? "棍母" : "旧昵称" })
        };
    }
}
