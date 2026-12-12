using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Http.Features;

internal sealed record PresenceReport(string? Version, Guid Session, int Seq, string? State);

internal static partial class GamePresence
{
    [GeneratedRegex(@"^[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}$", RegexOptions.CultureInvariant)]
    internal static partial Regex GameVersion();

    public static void Map(WebApplication app, string website, string gameLoginKey)
    {
        var destination = new Uri(new Uri(website), "/api/v1/game-presence/heartbeat");
        var key = Convert.ToHexString(HMACSHA256.HashData(
            Encoding.UTF8.GetBytes(gameLoginKey), "cu.game-presence.v1"u8)).ToLowerInvariant();

        app.MapPost("/api/game-presence", async (HttpContext context, AccountApi accounts, Relay relay,
            IHttpClientFactory clients) =>
        {
            context.Response.Headers.CacheControl = "no-store";
            if (!context.Request.IsHttps) return Results.StatusCode(403);
            if (await accounts.Authenticate(context) is not { WebsiteId: { } userId } player)
                return Results.Unauthorized();
            if (context.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } limit)
                limit.MaxRequestBodySize = 2048;
            if (!context.Request.HasJsonContentType()) return Results.BadRequest();
            try
            {
                var report = await context.Request.ReadFromJsonAsync<PresenceReport>(context.RequestAborted);
                if (report is not { Version: { Length: <= 24 } version, Session: var session, Seq: > 0, State: var state } ||
                    session == Guid.Empty || !GameVersion().IsMatch(version) ||
                    state is not ("menu" or "playing" or "background")) return Results.BadRequest();
                var network = relay.PresenceMode(player.Id);
                if (state == "menu" && network != "solo") state = "lobby";
                using var request = new HttpRequestMessage(HttpMethod.Post, destination)
                {
                    Content = JsonContent.Create(new { userId, version, session, report.Seq, state, network })
                };
                request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", key);
                using var response = await clients.CreateClient("web-login").SendAsync(request,
                    HttpCompletionOption.ResponseHeadersRead, context.RequestAborted);
                return response.StatusCode == HttpStatusCode.NoContent ? Results.NoContent() : Results.StatusCode(503);
            }
            catch (System.Text.Json.JsonException) { return Results.BadRequest(); }
            catch (BadHttpRequestException error) { return Results.StatusCode(error.StatusCode); }
            catch (HttpRequestException) { return Results.StatusCode(503); }
            catch (OperationCanceledException) when (!context.RequestAborted.IsCancellationRequested)
            {
                return Results.StatusCode(503);
            }
        }).RequireRateLimiting("presence");
    }
}
