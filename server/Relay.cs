using System.Net;
using System.Collections.Concurrent;
using LiteNetLib;
using LiteNetLib.Utils;

sealed class Relay(AndroidProof proof, IConfiguration config, ILogger<Relay> log, GameModeration moderation) : BackgroundService
{
    private static readonly DeliveryMethod Ordered = DeliveryMethod.ReliableOrdered;
    private readonly EventBasedNetListener events = new();
    private NetManager transport = null!;
    private readonly Dictionary<string, Lobby> rooms = new(StringComparer.Ordinal);
    private readonly Dictionary<NetPeer, Member> members = new();
    private LobbyListing[] listings = [];
    private HashSet<string> online = new(StringComparer.Ordinal);
    private Dictionary<string, string> playerRooms = new(StringComparer.Ordinal);
    private RoomPresencePlayer[] roomPresence = [];
    private Guid[] moderationSubjects = [];
    private readonly ConcurrentDictionary<Guid, byte> pendingBlocks = new();
    private Dictionary<string, string> playerModes = new(StringComparer.Ordinal);
    private readonly ConcurrentDictionary<string, string> pendingNames = new(StringComparer.Ordinal);

    internal void UpdateName(string id, string name)
    {
        if (IsOnline(id)) pendingNames[id] = name;
    }

    // 在中继线程更新房间及玩家列表，HTTP 请求线程不接触连接对象。
    private void RefreshRoster()
    {
        if (pendingNames.IsEmpty) return;
        var changed = new HashSet<Lobby>();
        foreach (var id in pendingNames.Keys)
        {
            if (!pendingNames.TryRemove(id, out var name)) continue;
            foreach (var player in members.Values)
            {
                if (player.User.Id != id || player.User.Username == name) continue;
                player.User = player.User with { Username = name };
                changed.Add(player.Room);
            }
        }
        if (changed.Count == 0) return;
        foreach (var lobby in changed) SendRoster(lobby);
        Publish();
    }

    internal sealed record RoomPresencePlayer(Guid UserId, string Network, string RoomId);
    internal RoomPresencePlayer[] RoomPresence => Volatile.Read(ref roomPresence);
    internal Guid[] ModerationSubjects => Volatile.Read(ref moderationSubjects);
    internal void DisconnectBlocked(Guid[] subjects)
    {
        foreach (var subject in subjects) pendingBlocks.TryAdd(subject, 0);
    }

    // Read and mutate peers only on the UDP relay thread, never in the HTTP worker.
    private void ApplyModeration()
    {
        if (pendingBlocks.IsEmpty) return;
        foreach (var subject in pendingBlocks.Keys)
        {
            if (!pendingBlocks.TryRemove(subject, out _) || !moderation.IsBlocked(subject)) continue;
            foreach (var member in members.Values.Where(m => m.User.WebsiteId == subject).ToArray())
            {
                if (!members.ContainsKey(member.Peer)) continue;
                Leave(member.Peer, 8);
                member.Peer.Disconnect([0, 8]);
            }
        }
    }

    internal LobbyListing[] Lobbies => Volatile.Read(ref listings);
    internal bool IsOnline(string id) => Volatile.Read(ref online).Contains(id);
    internal bool IsInRoom(string accountId, string roomId) =>
        Volatile.Read(ref playerRooms).TryGetValue(accountId, out var currentRoom) && currentRoom == roomId;
    internal string PresenceMode(string accountId) => Volatile.Read(ref playerModes).GetValueOrDefault(accountId, "solo");

    protected override async Task ExecuteAsync(CancellationToken stop)
    {
        events.ConnectionRequestEvent += Admit;
        events.PeerDisconnectedEvent += (peer, reason) => Leave(peer, reason.Reason == DisconnectReason.Timeout ? (byte)1 : (byte)0);
        events.NetworkReceiveEvent += Receive;
        events.NetworkReceiveUnconnectedEvent += Probe;
        transport = new NetManager(events) { UnconnectedMessagesEnabled = true };
        var address = IPAddress.Parse(config["CU_UDP_BIND"] ?? "127.0.0.1");
        int port = config.GetValue("CU_UDP_PORT", 7777);
        if (!transport.Start(address, address.Equals(IPAddress.Any) ? IPAddress.IPv6Any : IPAddress.IPv6Loopback, port))
            throw new InvalidOperationException($"无法绑定 UDP {address}:{port}");
        log.LogInformation("UDP 中继已监听 {Address}:{Port}", address, port);
        try
        {
            using var tick = new PeriodicTimer(TimeSpan.FromMilliseconds(10));
            while (await tick.WaitForNextTickAsync(stop))
            {
                transport.PollEvents();
                RefreshRoster();
                ApplyModeration();
            }
        }
        finally { transport.Stop(); }
    }

    private void Admit(ConnectionRequest request)
    {
        if (!JoinRequest.TryRead(request.Data, out var join)) { request.RejectForce(); return; }
        if (join.RelayVersion != 4) { Reject(request, 2); return; }
        if (join.GameProtocol != 92 || join.Build != "4.3.5.34532.2" || join.GameVersion != "1.1.0a") { Reject(request, 3); return; }
        if (join.Token.Length == 0) { Reject(request, 5); return; }
        var user = proof.Redeem(join.Ticket, join.Token);
        if (user is null) { Reject(request, 19); return; }
        if (user.WebsiteId is Guid subject && moderation.IsBlocked(subject))
        { Reject(request, 8); return; }
        if (IsOnline(user.Id)) { Reject(request, 20); return; }
        if (members.Count >= 256) { Reject(request, 16); return; }

        if (join.Create)
        {
            if (rooms.Count >= 32) { Reject(request, 11); return; }
            var peer = request.Accept();
            if (peer is null) return;
            string id = Guid.NewGuid().ToString("N")[..16];
            var lobby = new Lobby(id, Clean(join.RoomName, user.Username), Math.Clamp((int)join.Capacity, 2, 32),
                Clean(join.Preset, "normal"), join.Password);
            var host = new Member(peer, user, lobby, 1);
            lobby.Peers.Add(1, host);
            members.Add(peer, host);
            rooms.Add(id, lobby);
            Send(peer, 1, writer => { writer.Put(id); writer.Put((byte)1); });
            SendRoster(lobby);
        }
        else
        {
            if (!rooms.TryGetValue(join.RoomId, out var lobby)) { Reject(request, 9); return; }
            if (lobby.Bans.Contains(user.Id)) { Reject(request, 8); return; }
            if (lobby.Peers.Count >= lobby.Capacity) { Reject(request, 10); return; }
            if (lobby.Password.Length != 0 && lobby.Password != join.Password)
            { Reject(request, join.Password.Length == 0 ? (byte)17 : (byte)18); return; }

            byte slot = Enumerable.Range(2, 31).Select(number => (byte)number).First(number => !lobby.Peers.ContainsKey(number));
            var peer = request.Accept();
            if (peer is null) return;
            var member = new Member(peer, user, lobby, slot);
            Send(peer, 2, writer =>
            {
                writer.Put(lobby.Id);
                writer.Put(slot);
                writer.Put(lobby.Peers[1].User.Username);
                writer.Put((byte)lobby.Capacity);
            });
            foreach (var present in lobby.Peers.Values)
                Send(present.Peer, 3, writer =>
                {
                    writer.Put(slot);
                    writer.Put(user.Username);
                    writer.Put(user.Id);
                    writer.Put(true);
                });
            lobby.Peers.Add(slot, member);
            members.Add(peer, member);
            if (lobby.Settings is { } settings) Send(peer, 13, writer => writer.Put(settings));
            SendRoster(lobby);
        }

        Publish();
    }

    private void Receive(NetPeer peer, NetPacketReader reader, byte channel, DeliveryMethod delivery)
    {
        try
        {
            if (!members.TryGetValue(peer, out var source) || !source.TakePacket() || !reader.TryGetByte(out byte message)) return;
            var lobby = source.Room;
            if (message == 0)
            {
                if (source.Slot == 1)
                {
                    if (!reader.TryGetByte(out byte target)) return;
                    if (reader.AvailableBytes is 0 or > 60000) return;
                    var writer = new NetDataWriter();
                    writer.Put((byte)0);
                    writer.Put(reader.RawData, reader.Position, reader.AvailableBytes);
                    foreach (var guest in lobby.Peers.Values)
                        if (guest.Slot != 1 && (target == 255 || guest.Slot == target)) guest.Peer.Send(writer, channel, delivery);
                }
                else
                {
                    if (reader.AvailableBytes is 0 or > 60000) return;
                    var writer = new NetDataWriter();
                    writer.Put((byte)0);
                    writer.Put(source.Slot);
                    writer.Put(reader.RawData, reader.Position, reader.AvailableBytes);
                    lobby.Peers[1].Peer.Send(writer, channel, delivery);
                }
                return;
            }

            if (source.Slot != 1) return;
            switch (message)
            {
                case 7 or 12 when reader.TryGetByte(out byte target) && target != 1 && lobby.Peers.TryGetValue(target, out var guest):
                    if (message == 12 && lobby.Bans.Count < 512) lobby.Bans.Add(guest.User.Id);
                    var reason = message == 12 ? (byte)8 : (byte)2;
                    Leave(guest.Peer, reason);
                    guest.Peer.Disconnect([0, reason]);
                    break;
                case 8:
                    if (TryString(reader, 64, out var name) && reader.TryGetByte(out _) && reader.TryGetByte(out byte maximum) &&
                        TryString(reader, 64, out var preset) && TryString(reader, 256, out _))
                    {
                        lobby.Name = Clean(name, lobby.Name);
                        lobby.Capacity = Math.Clamp((int)maximum, Math.Max(2, lobby.Peers.Count), 32);
                        lobby.Preset = Clean(preset, lobby.Preset);
                        Publish();
                    }
                    break;
                case 13:
                    if (TryString(reader, 16384, out var settings))
                    {
                        lobby.Settings = settings;
                        foreach (var present in lobby.Peers.Values)
                            if (present.Slot != 1) Send(present.Peer, 13, writer => writer.Put(settings));
                    }
                    break;
            }
        }
        catch (TooBigPacketException)
        {
            // LiteNetLib 只允许可靠信道分片，忽略无法用原信道转发的数据包。
        }
        finally { reader.Recycle(); }
    }

    private void Probe(IPEndPoint endpoint, NetPacketReader reader, UnconnectedMessageType type)
    {
        try
        {
            if (type != UnconnectedMessageType.BasicMessage || reader.AvailableBytes != 9 || reader.GetByte() != 197) return;
            var writer = new NetDataWriter();
            writer.Put((byte)198);
            writer.Put(reader.GetLong());
            transport.SendUnconnectedMessage(writer, endpoint);
        }
        finally { reader.Recycle(); }
    }

    private void Leave(NetPeer peer, byte reason)
    {
        if (!members.Remove(peer, out var leaving)) return;
        var lobby = leaving.Room;
        lobby.Peers.Remove(leaving.Slot);
        if (leaving.Slot == 1)
        {
            rooms.Remove(lobby.Id);
            foreach (var guest in lobby.Peers.Values)
            {
                members.Remove(guest.Peer);
                guest.Peer.Disconnect([0, 5]);
            }
            lobby.Peers.Clear();
        }
        else
        {
            foreach (var remaining in lobby.Peers.Values)
                Send(remaining.Peer, 4, writer => { writer.Put(leaving.Slot); writer.Put(reason); });
            SendRoster(lobby);
        }
        Publish();
    }

    private void Publish()
    {
        Volatile.Write(ref listings, rooms.Values.Select(lobby => new LobbyListing(lobby.Id, lobby.Name,
            lobby.Peers[1].User.Username, lobby.Peers.Count, lobby.Capacity, lobby.Preset, lobby.Password.Length != 0,
            lobby.Peers[1].Peer.Ping)).ToArray());
        Volatile.Write(ref online, members.Values.Select(member => member.User.Id).ToHashSet(StringComparer.Ordinal));
        Volatile.Write(ref playerRooms, members.Values.ToDictionary(member => member.User.Id, member => member.Room.Id,
            StringComparer.Ordinal));
        Volatile.Write(ref playerModes, members.Values.ToDictionary(member => member.User.Id,
            member => member.Slot == 1 ? "host" : "guest", StringComparer.Ordinal));
        Volatile.Write(ref moderationSubjects, members.Values.Select(member => member.User.WebsiteId)
            .OfType<Guid>().Where(subject => subject != Guid.Empty).Distinct().ToArray());
        // A website account linked to multiple relay connections is ambiguous; do not
        // publish an arbitrary room. The immutable snapshot is read off the UDP thread.
        Volatile.Write(ref roomPresence, members.Values
            .Where(member => member.User.WebsiteId is not null)
            .GroupBy(member => member.User.WebsiteId.GetValueOrDefault())
            .Where(group => group.Key != Guid.Empty && group.Count() == 1)
            .Select(group =>
            {
                var member = group.Single();
                return new RoomPresencePlayer(group.Key, member.Slot == 1 ? "host" : "guest", member.Room.Id);
            }).ToArray());
    }

    private static void SendRoster(Lobby lobby)
    {
        var writer = new NetDataWriter();
        writer.Put((byte)11);
        writer.Put((byte)lobby.Peers.Count);
        foreach (var member in lobby.Peers.Values)
        {
            writer.Put(member.Slot);
            writer.Put(member.User.Username);
            writer.Put(true);
            writer.Put(member.Peer.Ping);
        }
        foreach (var member in lobby.Peers.Values) member.Peer.Send(writer, Ordered);
    }

    private static void Send(NetPeer peer, byte type, Action<NetDataWriter> content)
    {
        var writer = new NetDataWriter();
        writer.Put(type);
        content(writer);
        peer.Send(writer, Ordered);
    }

    private static void Reject(ConnectionRequest request, byte reason) => request.Reject([reason]);

    private static bool TryString(NetDataReader reader, int limit, out string text) =>
        reader.TryGetString(out text) && text.Length <= limit;

    private static string Clean(string value, string fallback)
    {
        var result = string.Concat(value.Where(ch => !char.IsControl(ch))).Trim();
        return result.Length == 0 ? fallback : result;
    }

    internal sealed record LobbyListing(string Id, string Name, string HostName, int Players, int MaxPlayers, string Preset,
        bool Passworded, int Ping, int Layer = 0, string HostAddress = "");

    private sealed class Lobby(string id, string name, int capacity, string preset, string password)
    {
        internal string Id { get; } = id;
        internal string Name { get; set; } = name;
        internal int Capacity { get; set; } = capacity;
        internal string Preset { get; set; } = preset;
        internal string Password { get; } = password;
        internal string? Settings { get; set; }
        internal Dictionary<byte, Member> Peers { get; } = new();
        internal HashSet<string> Bans { get; } = new(StringComparer.Ordinal);
    }

    private sealed class Member(NetPeer peer, GameAccount user, Lobby room, byte slot)
    {
        private long second = 0;
        private int packets = 0;
        internal NetPeer Peer { get; } = peer;
        internal GameAccount User { get; set; } = user;
        internal Lobby Room { get; } = room;
        internal byte Slot { get; } = slot;

        internal bool TakePacket()
        {
            long now = Environment.TickCount64 / 1000;
            if (now != second) { second = now; packets = 0; }
            return ++packets <= 1500;
        }
    }

    private sealed record JoinRequest(int RelayVersion, int GameProtocol, string Build, bool Create, string Token,
        string RoomName, byte Capacity, string RoomId, string Preset, string Password, string GameVersion, string Ticket)
    {
        internal static bool TryRead(NetDataReader reader, [System.Diagnostics.CodeAnalysis.NotNullWhen(true)] out JoinRequest? join)
        {
            join = null;
            if (reader.AvailableBytes > 2048 || !TryString(reader, 32, out var key) || key != "CasualtiesRelay" ||
                !reader.TryGetInt(out int relay) || !reader.TryGetInt(out int game) || !TryString(reader, 32, out var build) ||
                !reader.TryGetByte(out byte mode) || mode > 1 || !TryString(reader, 1024, out var token) ||
                !TryString(reader, 64, out _) || !TryString(reader, 64, out var name) ||
                !reader.TryGetByte(out var capacity) || !TryString(reader, 64, out var room) ||
                !TryString(reader, 64, out var preset) || !TryString(reader, 128, out var password) ||
                !reader.TryGetByte(out _) || !TryString(reader, 128, out _) || !reader.TryGetLong(out _) ||
                !TryString(reader, 256, out _) || !TryString(reader, 32, out var gameVersion) ||
                !TryString(reader, 128, out var ticket) || reader.AvailableBytes != 0) return false;
            join = new(relay, game, build, mode == 0, token, name, capacity, room, preset, password, gameVersion, ticket);
            return true;
        }
    }
}
