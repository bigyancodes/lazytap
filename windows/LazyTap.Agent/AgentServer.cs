using System.Buffers.Binary;
using System.Collections.Concurrent;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;

namespace LazyTap.Agent;

/// <summary>One paired phone.</summary>
internal sealed class Session
{
    public required string Token { get; init; }
    public required IPAddress Address { get; init; }
    public required string DeviceName { get; init; }
    public uint LastSequence { get; set; }
}

/// <summary>
/// TCP server for pairing + commands (port 47800) and UDP receiver for motion (port 47801).
/// Protocol: docs/protocol-v0.md
/// </summary>
internal sealed class AgentServer
{
    public const int TcpPort = 47800;
    public const int UdpPort = 47801;

    private const int MaxPinFailures = 5;
    private static readonly TimeSpan PinLockout = TimeSpan.FromSeconds(60);
    private static readonly TimeSpan HelloTimeout = TimeSpan.FromSeconds(10);
    private static readonly UTF8Encoding Utf8NoBom = new(encoderShouldEmitUTF8Identifier: false);

    private readonly string _pin;
    private readonly ConcurrentDictionary<string, Session> _sessions = new(StringComparer.OrdinalIgnoreCase);
    private readonly object _authGate = new();
    private int _pinFailures;
    private DateTime _lockedUntilUtc = DateTime.MinValue;

    public AgentServer(string pin) => _pin = pin;

    public async Task RunAsync(CancellationToken ct)
    {
        var listener = new TcpListener(IPAddress.Any, TcpPort);
        listener.Start();
        using var udp = new UdpClient(new IPEndPoint(IPAddress.Any, UdpPort));
        var udpLoop = Task.Run(() => ReceiveMotionAsync(udp, ct), CancellationToken.None);

        Log.Ok($"Listening on TCP {TcpPort} and UDP {UdpPort}. Waiting for your phone...");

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
            // Ctrl+C
        }
        finally
        {
            listener.Stop();
            udp.Close();
            await udpLoop;
        }
    }

    // ---------- TCP: pairing + commands ----------

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        var remote = Normalize(((IPEndPoint)client.Client.RemoteEndPoint!).Address);
        Session? session = null;

        try
        {
            client.NoDelay = true;
            var stream = client.GetStream();
            using var reader = new StreamReader(stream, Utf8NoBom);
            using var writer = new StreamWriter(stream, Utf8NoBom) { AutoFlush = true, NewLine = "\n" };

            string? hello;
            using (var helloCts = CancellationTokenSource.CreateLinkedTokenSource(ct))
            {
                helloCts.CancelAfter(HelloTimeout);
                hello = await reader.ReadLineAsync(helloCts.Token);
            }
            if (hello is null) return;

            var (accepted, reason, deviceName) = Authenticate(hello);
            if (!accepted)
            {
                await writer.WriteLineAsync($"DENIED {reason}");
                Log.Warn($"Pairing refused for {remote}: {reason}");
                return;
            }

            session = new Session
            {
                Token = Convert.ToHexString(RandomNumberGenerator.GetBytes(16)),
                Address = remote,
                DeviceName = deviceName,
            };
            _sessions[session.Token] = session;

            await writer.WriteLineAsync($"WELCOME {session.Token} {ToBase64(Environment.MachineName)}");
            Log.Ok($"Connected: {deviceName} ({remote})");

            while (!ct.IsCancellationRequested)
            {
                var line = await reader.ReadLineAsync(ct);
                if (line is null) break;
                if (line.Length == 0) continue;

                var reply = CommandHandler.Handle(line);
                if (reply is not null) await writer.WriteLineAsync(reply);
            }
        }
        catch (Exception ex) when (ex is IOException or SocketException or OperationCanceledException or ObjectDisposedException)
        {
            // Connection dropped or agent shutting down.
        }
        catch (Exception ex)
        {
            Log.Error($"Unexpected error with {remote}: {ex.Message}");
        }
        finally
        {
            if (session is not null)
            {
                _sessions.TryRemove(session.Token, out _);
                Log.Info($"Disconnected: {session.DeviceName} ({remote})");
            }
            client.Dispose();
        }
    }

    private (bool Accepted, string Reason, string DeviceName) Authenticate(string hello)
    {
        // HELLO LT1 <pin> <base64(deviceName)>
        var parts = hello.Split(' ', StringSplitOptions.RemoveEmptyEntries);
        if (parts.Length < 3 || parts[0] != "HELLO" || parts[1] != "LT1")
            return (false, "This app version isn't supported. Update LazyTap on both devices.", "");

        lock (_authGate)
        {
            if (DateTime.UtcNow < _lockedUntilUtc)
                return (false, "Too many wrong PINs. Wait a minute and try again.", "");

            var pinMatches = CryptographicOperations.FixedTimeEquals(
                Encoding.ASCII.GetBytes(parts[2]), Encoding.ASCII.GetBytes(_pin));

            if (!pinMatches)
            {
                _pinFailures++;
                if (_pinFailures >= MaxPinFailures)
                {
                    _pinFailures = 0;
                    _lockedUntilUtc = DateTime.UtcNow + PinLockout;
                    return (false, "Too many wrong PINs. Wait a minute and try again.", "");
                }
                return (false, "Wrong PIN. Check the number shown on your PC.", "");
            }

            _pinFailures = 0;
        }

        var deviceName = parts.Length > 3 ? FromBase64(parts[3]) ?? "Phone" : "Phone";
        return (true, "", deviceName);
    }

    // ---------- UDP: pointer motion ----------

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
        // "LT" | version | type | token[16] | seq u32 | dx i16 | dy i16  (28 bytes, big-endian)
        if (data.Length < 28 || data[0] != (byte)'L' || data[1] != (byte)'T' || data[2] != 1) return;

        var token = Convert.ToHexString(data, 4, 16);
        if (!_sessions.TryGetValue(token, out var session)) return;
        if (!session.Address.Equals(sender)) return;

        var sequence = BinaryPrimitives.ReadUInt32BigEndian(data.AsSpan(20, 4));
        lock (session)
        {
            // Drop old or repeated packets (wrap-around safe).
            if ((int)(sequence - session.LastSequence) <= 0) return;
            session.LastSequence = sequence;
        }

        var dx = BinaryPrimitives.ReadInt16BigEndian(data.AsSpan(24, 2));
        var dy = BinaryPrimitives.ReadInt16BigEndian(data.AsSpan(26, 2));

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

    // ---------- helpers ----------

    private static IPAddress Normalize(IPAddress address) =>
        address.IsIPv4MappedToIPv6 ? address.MapToIPv4() : address;

    private static string ToBase64(string text) => Convert.ToBase64String(Encoding.UTF8.GetBytes(text));

    private static string? FromBase64(string value)
    {
        try
        {
            var name = Encoding.UTF8.GetString(Convert.FromBase64String(value)).Trim();
            return name.Length is > 0 and <= 64 ? name : null;
        }
        catch (FormatException)
        {
            return null;
        }
    }
}
