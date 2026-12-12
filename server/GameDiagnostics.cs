using System.Net;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Microsoft.AspNetCore.Http.Features;

internal static class GameDiagnostics
{
    public static void Map(WebApplication app, string website, string gameLoginKey)
    {
        var destination = new Uri(new Uri(website), "/api/v1/game-diagnostics/ingest");
        var writeKey = Convert.ToHexString(HMACSHA256.HashData(
            Encoding.UTF8.GetBytes(gameLoginKey), "cu.game-diagnostics.ingest.v1"u8)).ToLowerInvariant();
        app.MapPost("/api/game-diagnostics", async (HttpContext context, AccountApi accounts, IHttpClientFactory clients) =>
        {
            context.Response.Headers.CacheControl = "no-store";
            if (!context.Request.IsHttps) return Results.StatusCode(403);
            if (await accounts.Authenticate(context) is null) return Results.Unauthorized();
            if (!context.Request.HasJsonContentType()) return Results.BadRequest();
            if (context.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } limit)
                limit.MaxRequestBodySize = 24 * 1024;

            try
            {
                using var data = await JsonDocument.ParseAsync(context.Request.Body,
                    new JsonDocumentOptions { MaxDepth = 8 }, context.RequestAborted);
                using var request = new HttpRequestMessage(HttpMethod.Post, destination);
                request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", writeKey);
                request.Content = new StringContent(data.RootElement.GetRawText(), Encoding.UTF8, "application/json");
                using var response = await clients.CreateClient("web-login").SendAsync(
                    request, HttpCompletionOption.ResponseHeadersRead, context.RequestAborted);
                return response.StatusCode switch
                {
                    HttpStatusCode.NoContent => Results.NoContent(),
                    HttpStatusCode.BadRequest => Results.BadRequest(),
                    HttpStatusCode.RequestEntityTooLarge => Results.StatusCode(413),
                    HttpStatusCode.TooManyRequests => Results.StatusCode(429),
                    _ => Results.StatusCode(503)
                };
            }
            catch (JsonException) { return Results.BadRequest(); }
            catch (BadHttpRequestException error) { return Results.StatusCode(error.StatusCode); }
            catch (HttpRequestException) { return Results.StatusCode(503); }
            catch (OperationCanceledException) when (!context.RequestAborted.IsCancellationRequested)
            {
                return Results.StatusCode(503);
            }
        }).RequireRateLimiting("diagnostics");
    }
}
