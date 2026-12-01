using System.Buffers.Binary;
using System.Collections.Concurrent;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;

namespace LazyTap.Agent;

/// <summary>One connected phone.</summary>
internal sealed class Session
{
    public required uint Id { get; init; }

    /// <summary>Per-connection key for signing UDP motion packets (HMAC-SHA256).</summary>
    public required byte[] Key { get; init; }

    public required string DeviceId { get; init; }
    public required string DeviceName { get; init; }
    public required IPAddress Address { get; init; }
    public required TcpClient Client { get; init; }
    public uint LastSequence { get; set; }
}

/// <summary>
/// TLS server for pairing + commands (TCP 47800), signed motion packets (UDP 47801)
/// and LAN discovery (UDP 47802). Protocol: docs/protocol-v2.md
/// </summary>
internal sealed class AgentServer
{
    public const int TcpPort = 47800;
    public const int UdpPort = 47801;
    public const int DiscoveryPort = 47802;
    private const string Protocol = "LT2";

    private const int MaxFailures = 5;
    private static readonly TimeSpan Lockout = TimeSpan.FromSeconds(60);
    private static readonly TimeSpan HandshakeTimeout = TimeSpan.FromSeconds(10);
    private static readonly UTF8Encoding Utf8NoBom = new(encoderShouldEmitUTF8Identifier: false);

    private readonly AgentIdentity _identity;
    private readonly DeviceStore _devices;
    private readonly PairingService _pairing;
    private readonly StateMonitor _monitor = new();
    private readonly CommandHandler _commands;
    private readonly ConcurrentDictionary<uint, Session> _sessions = new();
    private readonly object _authGate = new();
    private int _failures;
    private DateTime _lockedUntilUtc = DateTime.MinValue;

    /// <summary>Raised on a network thread: (phone name, connected?).</summary>
    public event Action<string, bool>? ConnectionChanged;

    public AgentServer(AgentIdentity identity, DeviceStore devices, PairingService pairing)
    {
        _identity = identity;
        _devices = devices;
        _pairing = pairing;
        _commands = new CommandHandler(_monitor);
        _devices.Changed += DropRemovedDevices;
    }

    public async Task RunAsync(CancellationToken ct)
    {
        var listener = new TcpListener(IPAddress.Any, TcpPort);
        listener.Start();
        using var motion = new UdpClient(new IPEndPoint(IPAddress.Any, UdpPort));
        using var discovery = new UdpClient(new IPEndPoint(IPAddress.Any, DiscoveryPort));

        var motionLoop = Task.Run(() => ReceiveMotionAsync(motion, ct), CancellationToken.None);
        var discoveryLoop = Task.Run(() => AnswerDiscoveryAsync(discovery, ct), CancellationToken.None);
        var stateLoop = Task.Run(() => _monitor.RunAsync(ct), CancellationToken.None);

        Log.Ok($"Listening on TCP {TcpPort}, UDP {UdpPort} and {DiscoveryPort}. Fingerprint {_identity.Fingerprint[..16]}…");

        try
        {
            while (!ct.IsCancellationRequested)
            {
                var client = await listener.AcceptTcpClientAsync(ct);
                _ = Task.Run(() => HandleClientAsync(client, ct), CancellationToken.None);
            }
        }
        catch (OperationCanceledException)
        {
            // Quitting.
        }
        finally
        {
            listener.Stop();
            motion.Close();
            discovery.Close();
            await Task.WhenAll(motionLoop, discoveryLoop, stateLoop);
        }
    }

    // ---------- TCP: TLS, pairing, authentication, commands ----------

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        var remote = Normalize(((IPEndPoint)client.Client.RemoteEndPoint!).Address);
        Session? session = null;

        try
        {
            client.NoDelay = true;
            using var tls = new SslStream(client.GetStream(), leaveInnerStreamOpen: false);

            using (var handshake = CancellationTokenSource.CreateLinkedTokenSource(ct))
            {
                handshake.CancelAfter(HandshakeTimeout);
                await tls.AuthenticateAsServerAsync(new SslServerAuthenticationOptions
                {
                    ServerCertificate = _identity.Certificate,
                    ClientCertificateRequired = false,
                    EnabledSslProtocols = SslProtocols.None, // let Windows pick the best (TLS 1.3 / 1.2)
                    CertificateRevocationCheckMode = X509RevocationMode.NoCheck,
                }, handshake.Token);
            }

            using var reader = new StreamReader(tls, Utf8NoBom);
            using var writer = new StreamWriter(tls, Utf8NoBom) { AutoFlush = true, NewLine = "\n" };

            string? firstLine;
            using (var hello = CancellationTokenSource.CreateLinkedTokenSource(ct))
            {
                hello.CancelAfter(HandshakeTimeout);
                firstLine = await reader.ReadLineAsync(hello.Token);
            }
            if (firstLine is null) return;

            var device = await AuthenticateAsync(firstLine, writer, remote);
            if (device is null) return;

            session = new Session
            {
                Id = NewSessionId(),
                Key = RandomNumberGenerator.GetBytes(32),
                DeviceId = device.Value.Id,
                DeviceName = device.Value.Name,
                Address = remote,
                Client = client,
            };
            _sessions[session.Id] = session;

            // Replies and pushed state can be written at the same time, so writes take turns.
            using var writeLock = new SemaphoreSlim(1, 1);
            async Task SendAsync(string text)
            {
                await writeLock.WaitAsync(ct);
                try
                {
                    await writer.WriteLineAsync(text);
                }
                finally
                {
                    writeLock.Release();
                }
            }

            await SendAsync(
                $"WELCOME {session.Id:X8} {Convert.ToHexString(session.Key)} {Util.ToBase64(Environment.MachineName)}");
            Log.Ok($"Connected: {session.DeviceName} ({remote})");
            ConnectionChanged?.Invoke(session.DeviceName, true);

            using var sessionCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            Task? pusher = null;
            try
            {
                while (!ct.IsCancellationRequested)
                {
                    var line = await reader.ReadLineAsync(ct);
                    if (line is null) break;
                    if (line.Length == 0) continue;

                    if (line == "SUBSCRIBE")
                    {
                        // The phone wants live now-playing / volume / brightness updates.
                        pusher ??= PushStateAsync(SendAsync, sessionCts.Token);
                        _monitor.Wake();
                        continue;
                    }

                    var reply = await _commands.HandleAsync(line);
                    if (reply is not null) await SendAsync(reply);
                }
            }
            finally
            {
                sessionCts.Cancel();
                if (pusher is not null) await pusher;
            }
        }
        catch (AuthenticationException ex)
        {
            Log.Warn($"Secure connection with {remote} failed: {ex.Message}");
        }
        catch (Exception ex) when (ex is IOException or SocketException or OperationCanceledException or ObjectDisposedException)
        {
            // Connection dropped, timed out, or the agent is quitting.
        }
        catch (Exception ex)
        {
            Log.Error($"Unexpected error with {remote}: {ex}");
        }
        finally
        {
            if (session is not null)
            {
                _sessions.TryRemove(session.Id, out _);
                Log.Info($"Disconnected: {session.DeviceName} ({remote})");
                ConnectionChanged?.Invoke(session.DeviceName, false);
            }
            client.Dispose();
        }
    }

    /// <summary>
    /// Sends "ART &lt;id&gt; &lt;base64 jpeg&gt;" when the artwork changes and "STATE &lt;base64 json&gt;"
    /// whenever the snapshot changes, until the phone disconnects.
    /// </summary>
    private async Task PushStateAsync(Func<string, Task> send, CancellationToken ct)
    {
        var lastVersion = -1;
        string? lastArtId = null;
        try
        {
            while (!ct.IsCancellationRequested)
            {
                var (version, json, artId, art) = _monitor.Snapshot();
                if (artId is not null && art is not null && artId != lastArtId)
                {
                    await send($"ART {artId} {Convert.ToBase64String(art)}");
                    lastArtId = artId;
                }
                if (version != lastVersion)
                {
                    await send($"STATE {Util.ToBase64(json)}");
                    lastVersion = version;
                }
                await Task.Delay(100, ct);
            }
        }
        catch (Exception ex) when (ex is OperationCanceledException or IOException or ObjectDisposedException)
        {
            // Phone disconnected.
        }
    }

    /// <summary>Handles "PAIR LT2 …" or "AUTH LT2 …". Returns the device, or null after sending DENIED.</summary>
    private async Task<(string Id, string Name)?> AuthenticateAsync(string line, StreamWriter writer, IPAddress remote)
    {
        var parts = line.Split(' ', StringSplitOptions.RemoveEmptyEntries);
        if (parts.Length < 4 || parts[1] != Protocol)
        {
            await DenyAsync(writer, remote, "This app version isn't supported. Update LazyTap on your phone and PC.");
            return null;
        }

        if (IsLockedOut())
        {
            await DenyAsync(writer, remote, "Too many failed attempts. Wait a minute and try again.");
            return null;
        }

        switch (parts[0])
        {
            case "PAIR":
            {
                if (!_pairing.TryConsume(parts[2]))
                {
                    RecordFailure();
                    await DenyAsync(writer, remote,
                        "This pairing code has expired or was already used. On the PC, open Pair new phone and scan again.");
                    return null;
                }

                ResetFailures();
                var name = Util.FromBase64(parts[3]) ?? "Phone";
                var (id, key) = _devices.Add(name);
                await writer.WriteLineAsync($"PAIRED {id} {key}");
                Log.Ok($"Paired a new phone: {name} ({remote})");
                _pairing.NotifyPaired(name);
                return (id, name);
            }

            case "AUTH":
            {
                var device = _devices.Verify(parts[2], parts[3]);
                if (device is null)
                {
                    RecordFailure();
                    await DenyAsync(writer, remote, "This phone isn't paired with this PC any more. Pair it again.");
                    return null;
                }

                ResetFailures();
                return (device.Id, device.Name);
            }

            default:
                await DenyAsync(writer, remote, "This app version isn't supported. Update LazyTap on your phone and PC.");
                return null;
        }
    }

    private static async Task DenyAsync(StreamWriter writer, IPAddress remote, string reason)
    {
        Log.Warn($"Refused {remote}: {reason}");
        await writer.WriteLineAsync($"DENIED {reason}");
    }

    private bool IsLockedOut()
    {
        lock (_authGate) return DateTime.UtcNow < _lockedUntilUtc;
    }

    private void RecordFailure()
    {
        lock (_authGate)
        {
            if (++_failures < MaxFailures) return;
            _failures = 0;
            _lockedUntilUtc = DateTime.UtcNow + Lockout;
            Log.Warn("Too many failed attempts. New connections are blocked for 60 seconds.");
        }
    }

    private void ResetFailures()
    {
        lock (_authGate) _failures = 0;
    }

    private uint NewSessionId()
    {
        while (true)
        {
            var id = BinaryPrimitives.ReadUInt32BigEndian(RandomNumberGenerator.GetBytes(4));
            if (id != 0 && !_sessions.ContainsKey(id)) return id;
        }
    }

    /// <summary>Disconnects phones that were just removed in "Paired phones".</summary>
    private void DropRemovedDevices()
    {
        var stillPaired = _devices.All.Select(d => d.Id).ToHashSet();
        foreach (var session in _sessions.Values)
        {
            if (stillPaired.Contains(session.DeviceId)) continue;
            Log.Info($"Removed {session.DeviceName}; closing its connection.");
            session.Client.Close();
        }
    }

    // ---------- UDP 47801: signed pointer motion ----------

    private async Task ReceiveMotionAsync(UdpClient udp, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            UdpReceiveResult packet;
            try
            {
                packet = await udp.ReceiveAsync(ct);
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException) { continue; } // e.g. ICMP "port unreachable" echoes on Windows

            HandleMotionPacket(packet.Buffer, Normalize(packet.RemoteEndPoint.Address));
        }
    }

    private void HandleMotionPacket(byte[] data, IPAddress sender)
    {
        // "LT" | ver=2 | type | sessionId u32 | seq u32 | dx i16 | dy i16 | HMAC-SHA256(key, bytes 0..15)[0..15]
        if (data.Length != 32 || data[0] != (byte)'L' || data[1] != (byte)'T' || data[2] != 2) return;

        var sessionId = BinaryPrimitives.ReadUInt32BigEndian(data.AsSpan(4, 4));
        if (!_sessions.TryGetValue(sessionId, out var session)) return;
        if (!session.Address.Equals(sender)) return;

        var expected = HMACSHA256.HashData(session.Key, data.AsSpan(0, 16));
        if (!CryptographicOperations.FixedTimeEquals(expected.AsSpan(0, 16), data.AsSpan(16, 16))) return;

        var sequence = BinaryPrimitives.ReadUInt32BigEndian(data.AsSpan(8, 4));
        lock (session)
        {
            // Drop old or replayed packets (wrap-around safe).
            if ((int)(sequence - session.LastSequence) <= 0) return;
            session.LastSequence = sequence;
        }

        var dx = BinaryPrimitives.ReadInt16BigEndian(data.AsSpan(12, 2));
        var dy = BinaryPrimitives.ReadInt16BigEndian(data.AsSpan(14, 2));

        switch (data[3])
        {
            case 1:
                InputService.Move(dx, dy);
                break;
            case 2:
                InputService.Scroll(dy);
                break;
        }
    }

    // ---------- UDP 47802: "where is my PC?" ----------

    private async Task AnswerDiscoveryAsync(UdpClient udp, CancellationToken ct)
    {
        var reply = Encoding.UTF8.GetBytes(
            $"LTHERE2 {_identity.Fingerprint} {TcpPort} {Util.ToBase64(Environment.MachineName)}");

        while (!ct.IsCancellationRequested)
        {
            UdpReceiveResult request;
            try
            {
                request = await udp.ReceiveAsync(ct);
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException) { continue; }

            if (request.Buffer.Length < 11 || Encoding.ASCII.GetString(request.Buffer, 0, 11) != "LTDISCOVER2") continue;

            try
            {
                await udp.SendAsync(reply, request.RemoteEndPoint, ct);
            }
            catch (Exception ex) when (ex is SocketException or OperationCanceledException or ObjectDisposedException)
            {
                // Ignore; the phone will ask again.
            }
        }
    }

    private static IPAddress Normalize(IPAddress address) =>
        address.IsIPv4MappedToIPv6 ? address.MapToIPv4() : address;
}
