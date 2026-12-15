using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.Extensions.Caching.Memory;

internal enum GameAccessDecision { Allowed, Blocked, Unavailable }

internal sealed class GameModeration(IHttpClientFactory clients, IConfiguration config) : IDisposable
{
    private readonly MemoryCache decisions = new(new MemoryCacheOptions { SizeLimit = 4096 });
    private readonly object sync = new();
    private long requests;

    internal async Task<GameAccessDecision> CheckTicketAsync(Guid? subject, CancellationToken cancel)
    {
        if (subject is null) return GameAccessDecision.Allowed; // Preserve non-website modes.
        var checkedSubjects = await CheckBatchAsync([subject.Value], cancel);
        if (checkedSubjects is null) return GameAccessDecision.Unavailable;
        return checkedSubjects.Contains(subject.Value) ? GameAccessDecision.Blocked : GameAccessDecision.Allowed;
    }

    internal bool IsBlocked(Guid subject) =>
        decisions.TryGetValue<Observation>(subject, out var observation) && observation?.Blocked == true;

    internal async Task<Guid[]?> CheckBatchAsync(Guid[] subjects, CancellationToken cancel)
    {
        if (subjects.Length == 0) return [];
        if (subjects.Length > 256 || subjects.Any(subject => subject == Guid.Empty) ||
            config["CU_BROWSER_LOGIN_KEY"] is not { Length: >= 32 } key ||
            !Uri.TryCreate(config["CU_BROWSER_LOGIN_WEBSITE"], UriKind.Absolute, out var site) ||
            site.Scheme != Uri.UriSchemeHttps)
            return null;

        var sequence = Interlocked.Increment(ref requests);
        using var timer = CancellationTokenSource.CreateLinkedTokenSource(cancel);
        timer.CancelAfter(TimeSpan.FromSeconds(2));
        using var request = new HttpRequestMessage(HttpMethod.Post, new Uri(site, "/api/v1/auth/game/access"));
        request.Headers.Add("X-Game-Login-Key", key);
        request.Content = JsonContent.Create(new { subjects });
        try
        {
            using var response = await clients.CreateClient("web-login").SendAsync(request,
                HttpCompletionOption.ResponseHeadersRead, timer.Token);
            if (!response.IsSuccessStatusCode) return null;
            await response.Content.LoadIntoBufferAsync(16384).WaitAsync(timer.Token);
            var result = await response.Content.ReadFromJsonAsync<AccessResult>(cancellationToken: timer.Token);
            if (result?.Blocked is not { } blocked || blocked.Length > subjects.Length ||
                blocked.Distinct().Count() != blocked.Length || !blocked.All(subjects.Contains))
                return null;
            var denied = blocked.ToHashSet();
            lock (sync)
            {
                foreach (var subject in subjects)
                {
                    if (decisions.TryGetValue<Observation>(subject, out var before) && before?.Sequence > sequence)
                        continue;
                    decisions.Set(subject, new Observation(sequence, denied.Contains(subject)),
                        new MemoryCacheEntryOptions().SetAbsoluteExpiration(TimeSpan.FromSeconds(45)).SetSize(1));
                }
                // An older positive response cannot override a later authoritative denial.
                return subjects.Where(subject => denied.Contains(subject) || IsBlocked(subject)).ToArray();
            }
        }
        catch (Exception error) when (error is HttpRequestException or OperationCanceledException or JsonException or NotSupportedException)
        {
            return null;
        }
    }

    public void Dispose() => decisions.Dispose();
    private sealed record AccessResult(Guid[]? Blocked);
    private sealed record Observation(long Sequence, bool Blocked);
}

internal sealed class GameModerationWatcher(Relay relay, GameModeration moderation) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stop)
    {
        using var tick = new PeriodicTimer(TimeSpan.FromSeconds(5));
        while (await tick.WaitForNextTickAsync(stop))
        {
            var subjects = relay.ModerationSubjects;
            if (subjects.Length == 0) continue;
            var blocked = await moderation.CheckBatchAsync(subjects, stop);
            // Only explicit successful decisions can disconnect already admitted players.
            if (blocked is { Length: > 0 }) relay.DisconnectBlocked(blocked);
        }
    }
}
