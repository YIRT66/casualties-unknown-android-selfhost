using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;

// The relay publishes the whole authorized room membership, independently of
// mobile heartbeats. Nothing here runs on the UDP polling thread.
internal sealed class RoomPresencePublisher(
    Relay relay, IHttpClientFactory clients, ILogger<RoomPresencePublisher> logger,
    string website, string gameLoginKey) : BackgroundService
{
    private readonly Guid source = Guid.NewGuid();
    private readonly Uri destination = new(new Uri(website), "/api/v1/game-presence/rooms");
    private readonly string key = Convert.ToHexString(HMACSHA256.HashData(
        Encoding.UTF8.GetBytes(gameLoginKey), "cu.game-presence.v1"u8)).ToLowerInvariant();

    protected override async Task ExecuteAsync(CancellationToken stop)
    {
        using var client = clients.CreateClient("web-login");
        using var timer = new PeriodicTimer(TimeSpan.FromSeconds(15));
        var mayHaveServerRows = false;
        var failureLogged = false;
        while (await timer.WaitForNextTickAsync(stop))
        {
            var players = relay.RoomPresence;
            if (players.Length == 0 && !mayHaveServerRows) continue;
            // A timed-out upload may have reached the API; still flush after everyone leaves.
            mayHaveServerRows |= players.Length > 0;
            try
            {
                using var request = new HttpRequestMessage(HttpMethod.Post, destination)
                {
                    Content = JsonContent.Create(new { source, players })
                };
                request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", key);
                using var response = await client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, stop);
                if (response.StatusCode == HttpStatusCode.NoContent)
                {
                    mayHaveServerRows = players.Length > 0;
                    failureLogged = false;
                    continue;
                }
                if (!failureLogged)
                    logger.LogWarning("Room snapshot was not accepted (HTTP {Status}); will retry.", (int)response.StatusCode);
            }
            catch (HttpRequestException)
            {
                if (!failureLogged) logger.LogWarning("Room snapshot connection failed; will retry.");
            }
            catch (OperationCanceledException) when (!stop.IsCancellationRequested)
            {
                if (!failureLogged) logger.LogWarning("Room snapshot timed out; will retry.");
            }
            failureLogged = true;
        }
    }
}
