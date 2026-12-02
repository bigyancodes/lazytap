using System.Text;
using Windows.Devices.Bluetooth.Rfcomm;
using Windows.Networking.Sockets;
using Windows.Storage.Streams;

namespace LazyTap.Agent;

/// <summary>
/// Lets paired phones connect over Bluetooth (RFCOMM) when there's no Wi-Fi.
/// The phone must already be paired with this PC in Windows' Bluetooth settings.
/// </summary>
internal sealed class BluetoothServer : IDisposable
{
    /// <summary>Must match LazyTapClient.BLUETOOTH_SERVICE_UUID on the phone.</summary>
    public static readonly Guid ServiceUuid = new("6c4df600-1a2b-4c3d-8e9f-4c617a795461");

    private RfcommServiceProvider? _provider;
    private StreamSocketListener? _listener;

    /// <returns>False if this PC has no Bluetooth or it's turned off.</returns>
    public async Task<bool> StartAsync(Func<StreamSocket, Task> onConnection)
    {
        try
        {
            _provider = await RfcommServiceProvider.CreateAsync(RfcommServiceId.FromUuid(ServiceUuid));
            _listener = new StreamSocketListener();
            _listener.ConnectionReceived += (sender, args) => { _ = onConnection(args.Socket); };

            // Encrypted + authenticated link: only phones paired with this PC can connect.
            await _listener.BindServiceNameAsync(
                _provider.ServiceId.AsString(),
                SocketProtectionLevel.BluetoothEncryptionWithAuthentication);

            AddServiceName(_provider, "LazyTap");
            _provider.StartAdvertising(_listener);
            return true;
        }
        catch (Exception ex)
        {
            Log.Info($"Bluetooth not available ({ex.Message}). Wi-Fi still works.");
            Dispose();
            return false;
        }
    }

    /// <summary>Shows "LazyTap" as the service name to Bluetooth devices (SDP attribute 0x100).</summary>
    private static void AddServiceName(RfcommServiceProvider provider, string name)
    {
        const uint serviceNameAttributeId = 0x100;
        const byte textStringType = (4 << 3) | 5; // SDP type 4 (text), 1-byte length

        var bytes = Encoding.UTF8.GetBytes(name);
        using var writer = new DataWriter();
        writer.WriteByte(textStringType);
        writer.WriteByte((byte)bytes.Length);
        writer.WriteBytes(bytes);
        provider.SdpRawAttributes.Add(serviceNameAttributeId, writer.DetachBuffer());
    }

    public void Dispose()
    {
        try
        {
            _provider?.StopAdvertising();
        }
        catch (Exception)
        {
            // Already stopped.
        }
        _listener?.Dispose();
        _listener = null;
        _provider = null;
    }
}

/// <summary>Joins a Bluetooth socket's separate input and output streams into one Stream.</summary>
internal sealed class DuplexStream(Stream input, Stream output) : Stream
{
    public override bool CanRead => true;
    public override bool CanWrite => true;
    public override bool CanSeek => false;
    public override long Length => throw new NotSupportedException();

    public override long Position
    {
        get => throw new NotSupportedException();
        set => throw new NotSupportedException();
    }

    public override int Read(byte[] buffer, int offset, int count) => input.Read(buffer, offset, count);

    public override Task<int> ReadAsync(byte[] buffer, int offset, int count, CancellationToken ct) =>
        input.ReadAsync(buffer, offset, count, ct);

    public override ValueTask<int> ReadAsync(Memory<byte> buffer, CancellationToken ct = default) =>
        input.ReadAsync(buffer, ct);

    public override void Write(byte[] buffer, int offset, int count) => output.Write(buffer, offset, count);

    public override Task WriteAsync(byte[] buffer, int offset, int count, CancellationToken ct) =>
        output.WriteAsync(buffer, offset, count, ct);

    public override ValueTask WriteAsync(ReadOnlyMemory<byte> buffer, CancellationToken ct = default) =>
        output.WriteAsync(buffer, ct);

    public override void Flush() => output.Flush();

    public override Task FlushAsync(CancellationToken ct) => output.FlushAsync(ct);

    public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();

    public override void SetLength(long value) => throw new NotSupportedException();

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            input.Dispose();
            output.Dispose();
        }
        base.Dispose(disposing);
    }
}
