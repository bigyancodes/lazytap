using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using LazyTap.Agent;

Console.OutputEncoding = Encoding.UTF8;
Console.Title = "LazyTap Agent";

// A fresh random PIN every time the agent starts.
var pin = RandomNumberGenerator.GetInt32(0, 1_000_000).ToString("D6");

Console.ForegroundColor = ConsoleColor.Magenta;
Console.WriteLine();
Console.WriteLine("  LazyTap Agent v0.1  -  Stay lazy. Tap it.");
Console.ResetColor();
Console.WriteLine();
Console.WriteLine("  In the LazyTap app on your phone, enter:");
Console.WriteLine();

var addresses = LocalIPv4Addresses().ToList();
if (addresses.Count == 0)
{
    Console.WriteLine("    PC IP : (no network found - connect to Wi-Fi)");
}
foreach (var (adapter, ip) in addresses)
{
    Console.ForegroundColor = ConsoleColor.Cyan;
    Console.Write($"    PC IP : {ip}");
    Console.ResetColor();
    Console.WriteLine($"   ({adapter})");
}

Console.ForegroundColor = ConsoleColor.Cyan;
Console.WriteLine($"    PIN   : {pin[..3]} {pin[3..]}");
Console.ResetColor();
Console.WriteLine();
Console.WriteLine("  Phone and PC must be on the same Wi-Fi. Press Ctrl+C to stop.");
Console.WriteLine();

using var cts = new CancellationTokenSource();
Console.CancelKeyPress += (_, e) =>
{
    e.Cancel = true;
    cts.Cancel();
};

try
{
    await new AgentServer(pin).RunAsync(cts.Token);
}
catch (SocketException ex) when (ex.SocketErrorCode == SocketError.AddressAlreadyInUse)
{
    Log.Error($"Port {AgentServer.TcpPort} or {AgentServer.UdpPort} is already in use. Is another LazyTap Agent running?");
    return 1;
}

Log.Info("Agent stopped.");
return 0;

static IEnumerable<(string Adapter, string Ip)> LocalIPv4Addresses() =>
    NetworkInterface.GetAllNetworkInterfaces()
        .Where(n => n.OperationalStatus == OperationalStatus.Up
                    && n.NetworkInterfaceType is not (NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel))
        .SelectMany(n => n.GetIPProperties().UnicastAddresses
            .Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork)
            .Select(a => (n.Name, a.Address.ToString())));
