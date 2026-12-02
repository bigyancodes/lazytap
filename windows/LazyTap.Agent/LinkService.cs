using System.ComponentModel;
using System.Diagnostics;

namespace LazyTap.Agent;

/// <summary>Opens a web link sent from the phone in the PC's default browser.</summary>
internal static class LinkService
{
    /// <returns>False if it isn't an http(s) link: nothing else is ever opened.</returns>
    public static bool Open(string url)
    {
        if (!Uri.TryCreate(url.Trim(), UriKind.Absolute, out var uri) ||
            (uri.Scheme != Uri.UriSchemeHttp && uri.Scheme != Uri.UriSchemeHttps))
        {
            Log.Warn("Ignored a link that isn't http(s).");
            return false;
        }
        try
        {
            using var process = Process.Start(new ProcessStartInfo(uri.AbsoluteUri) { UseShellExecute = true });
            Log.Info($"Opened link from phone: {uri.Host}");
            return true;
        }
        catch (Exception ex) when (ex is Win32Exception or InvalidOperationException)
        {
            Log.Warn($"Couldn't open link: {ex.Message}");
            return false;
        }
    }
}
