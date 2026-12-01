using System.Security.Cryptography;
using System.Text.Json;

namespace LazyTap.Agent;

internal sealed class PairedDevice
{
    public required string Id { get; init; }
    public required string Name { get; init; }

    /// <summary>SHA-256 of the device key. The key itself is only stored on the phone.</summary>
    public required string KeyHash { get; init; }

    public required DateTimeOffset PairedAt { get; init; }
    public DateTimeOffset? LastSeen { get; set; }
}

/// <summary>Phones allowed to connect, saved in %LOCALAPPDATA%\LazyTap\devices.json.</summary>
internal sealed class DeviceStore
{
    private static readonly JsonSerializerOptions JsonOptions = new() { WriteIndented = true };

    private readonly object _gate = new();
    private readonly List<PairedDevice> _devices;

    /// <summary>Raised (on any thread) when a phone is added or removed.</summary>
    public event Action? Changed;

    public DeviceStore() => _devices = Load();

    public IReadOnlyList<PairedDevice> All
    {
        get
        {
            lock (_gate) return _devices.ToList();
        }
    }

    /// <summary>Registers a new phone; returns its id and secret key (base64) to send to it once.</summary>
    public (string Id, string Key) Add(string name)
    {
        var id = Convert.ToHexString(RandomNumberGenerator.GetBytes(8));
        var key = RandomNumberGenerator.GetBytes(32);
        lock (_gate)
        {
            _devices.Add(new PairedDevice
            {
                Id = id,
                Name = name,
                KeyHash = Convert.ToHexString(SHA256.HashData(key)),
                PairedAt = DateTimeOffset.Now,
                LastSeen = DateTimeOffset.Now,
            });
            Save();
        }
        Changed?.Invoke();
        return (id, Convert.ToBase64String(key));
    }

    /// <summary>Returns the device if the id/key pair is valid, otherwise null.</summary>
    public PairedDevice? Verify(string id, string keyBase64)
    {
        byte[] key;
        try
        {
            key = Convert.FromBase64String(keyBase64);
        }
        catch (FormatException)
        {
            return null;
        }

        var presented = SHA256.HashData(key);
        lock (_gate)
        {
            var device = _devices.FirstOrDefault(d => d.Id == id);
            if (device is null) return null;
            if (!CryptographicOperations.FixedTimeEquals(Convert.FromHexString(device.KeyHash), presented))
                return null;

            device.LastSeen = DateTimeOffset.Now;
            Save();
            return device;
        }
    }

    public void Remove(string id)
    {
        lock (_gate)
        {
            if (_devices.RemoveAll(d => d.Id == id) == 0) return;
            Save();
        }
        Changed?.Invoke();
    }

    private static List<PairedDevice> Load()
    {
        try
        {
            if (File.Exists(AppPaths.DevicesFile))
            {
                return JsonSerializer.Deserialize<List<PairedDevice>>(
                    File.ReadAllText(AppPaths.DevicesFile), JsonOptions) ?? [];
            }
        }
        catch (Exception ex) when (ex is JsonException or IOException)
        {
            Log.Warn($"Couldn't read paired devices ({ex.Message}). Starting with none.");
        }
        return [];
    }

    private void Save()
    {
        try
        {
            File.WriteAllText(AppPaths.DevicesFile, JsonSerializer.Serialize(_devices, JsonOptions));
        }
        catch (IOException ex)
        {
            Log.Error($"Couldn't save paired devices: {ex.Message}");
        }
    }
}
