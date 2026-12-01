using System.Security.Cryptography;
using System.Text;

namespace LazyTap.Agent;

/// <summary>
/// One-time pairing codes. A code exists only while the "Pair a phone" window is open,
/// works once, and expires after 5 minutes.
/// </summary>
internal sealed class PairingService
{
    public static readonly TimeSpan Lifetime = TimeSpan.FromMinutes(5);

    private readonly object _gate = new();
    private string? _code;
    private DateTime _expiresUtc;

    /// <summary>Raised (on a network thread) with the phone's name after a successful pairing.</summary>
    public event Action<string>? Paired;

    public (string Code, DateTime ExpiresUtc) NewCode()
    {
        lock (_gate)
        {
            _code = Util.Base64Url(RandomNumberGenerator.GetBytes(12));
            _expiresUtc = DateTime.UtcNow + Lifetime;
            return (_code, _expiresUtc);
        }
    }

    public void Cancel()
    {
        lock (_gate) _code = null;
    }

    /// <summary>True (and the code is used up) if it matches the current, unexpired code.</summary>
    public bool TryConsume(string code)
    {
        lock (_gate)
        {
            if (_code is null || DateTime.UtcNow > _expiresUtc) return false;
            var matches = CryptographicOperations.FixedTimeEquals(
                Encoding.ASCII.GetBytes(code), Encoding.ASCII.GetBytes(_code));
            if (matches) _code = null;
            return matches;
        }
    }

    public void NotifyPaired(string deviceName) => Paired?.Invoke(deviceName);
}
