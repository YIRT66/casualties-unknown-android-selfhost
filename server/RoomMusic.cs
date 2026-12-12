using Microsoft.AspNetCore.Http.Features;
using Microsoft.Extensions.Caching.Memory;

sealed class RoomMusic : IDisposable
{
    private const int MaxBytes = 12 * 1024 * 1024;
    private readonly MemoryCache tracks = new(new MemoryCacheOptions { SizeLimit = 128 * 1024 * 1024 });
    private readonly SemaphoreSlim uploads = new(4);

    private static bool IsHex(string value, int length) => value.Length == length &&
        value.All(character => character is >= '0' and <= '9' or >= 'a' and <= 'f');

    internal static void Map(WebApplication app)
    {
        const string path = "/api/room-music/{room}/{track}/{format}";
        app.MapPut(path, async (HttpContext context, string room, string track, string format,
            Relay relay, AccountApi accounts, RoomMusic music) =>
        {
            if (!ValidRoute(room, track, format)) return Results.NotFound();
            var account = await accounts.Authenticate(context);
            if (account is null) return Results.Unauthorized();
            if (!relay.IsInRoom(account.Id, room)) return Results.NotFound();
            if (context.Request.ContentLength is not (>= 16 and <= MaxBytes))
                return Results.StatusCode(StatusCodes.Status413PayloadTooLarge);
            if (!music.uploads.Wait(0)) return Results.StatusCode(StatusCodes.Status429TooManyRequests);
            try
            {
                if (context.Features.Get<IHttpMaxRequestBodySizeFeature>() is { IsReadOnly: false } limit)
                    limit.MaxRequestBodySize = MaxBytes;
                var data = new byte[(int)context.Request.ContentLength.Value];
                await context.Request.Body.ReadExactlyAsync(data, context.RequestAborted);
                if (!LooksLikeAudio(data, format)) return Results.StatusCode(StatusCodes.Status415UnsupportedMediaType);
                if (!relay.IsInRoom(account.Id, room)) return Results.NotFound();
                var key = (room, track, format);
                lock (music.tracks)
                {
                    if (music.tracks.TryGetValue(key, out _)) return Results.Conflict();
                    music.tracks.Set(key, data, new MemoryCacheEntryOptions
                    {
                        AbsoluteExpirationRelativeToNow = TimeSpan.FromMinutes(5),
                        Size = data.LongLength
                    });
                    return music.tracks.TryGetValue(key, out _) ? Results.NoContent() : Results.StatusCode(503);
                }
            }
            catch (EndOfStreamException) { return Results.BadRequest(); }
            finally { music.uploads.Release(); }
        }).RequireRateLimiting("write");

        app.MapGet(path, async (HttpContext context, string room, string track, string format,
            Relay relay, AccountApi accounts, RoomMusic music) =>
        {
            context.Response.Headers.CacheControl = "no-store";
            if (!ValidRoute(room, track, format)) return Results.NotFound();
            var account = await accounts.Authenticate(context);
            if (account is null) return Results.Unauthorized();
            if (!relay.IsInRoom(account.Id, room) ||
                !music.tracks.TryGetValue<byte[]>((room, track, format), out var data) || data is null)
                return Results.NotFound();
            return Results.Bytes(data, format == "mp3" ? "audio/mpeg" : "audio/" + format);
        }).RequireRateLimiting("profile");
    }

    private static bool ValidRoute(string room, string track, string format) =>
        IsHex(room, 16) && IsHex(track, 32) && format is "mp3" or "ogg" or "wav";

    private static bool LooksLikeAudio(ReadOnlySpan<byte> data, string format) => format switch
    {
        "mp3" => data.StartsWith("ID3"u8) || (data[0] == 0xff && (data[1] & 0xe0) == 0xe0),
        "ogg" => data.StartsWith("OggS"u8),
        "wav" => data.StartsWith("RIFF"u8) && data[8..].StartsWith("WAVE"u8),
        _ => false
    };

    public void Dispose()
    {
        tracks.Dispose();
        uploads.Dispose();
    }
}
