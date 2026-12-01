using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;

namespace LazyTap.Agent;

internal static class Util
{
    public static string ToBase64(string text) => Convert.ToBase64String(Encoding.UTF8.GetBytes(text));

    /// <summary>Decodes a short base64 name (device or PC); null if invalid or too long.</summary>
    public static string? FromBase64(string value)
    {
        try
        {
            var text = Encoding.UTF8.GetString(Convert.FromBase64String(value)).Trim();
            return text.Length is > 0 and <= 64 ? text : null;
        }
        catch (FormatException)
        {
            return null;
        }
    }

    /// <summary>URL-safe base64 without padding (for links and QR codes).</summary>
    public static string Base64Url(byte[] data) =>
        Convert.ToBase64String(data).TrimEnd('=').Replace('+', '-').Replace('/', '_');

    /// <summary>
    /// This PC's IPv4 addresses, normal Wi-Fi/Ethernet first and VPNs such as Tailscale last.
    /// </summary>
    public static IReadOnlyList<(string Adapter, string Ip)> LocalIPv4Addresses() =>
        NetworkInterface.GetAllNetworkInterfaces()
            .Where(n => n.OperationalStatus == OperationalStatus.Up
                        && n.NetworkInterfaceType is not (NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel))
            .SelectMany(n => n.GetIPProperties().UnicastAddresses
                .Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork)
                .Select(a => (Adapter: n.Name, Ip: a.Address.ToString(), Bytes: a.Address.GetAddressBytes())))
            .OrderBy(a => IsCarrierGradeNat(a.Bytes) ? 1 : 0) // 100.64.0.0/10 = Tailscale and similar
            .Select(a => (a.Adapter, a.Ip))
            .ToList();

    private static bool IsCarrierGradeNat(byte[] ip) => ip[0] == 100 && (ip[1] & 0xC0) == 64;
}
