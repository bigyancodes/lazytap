using System.ComponentModel;
using System.Diagnostics;

namespace LazyTap.Agent;

/// <summary>LazyTap's web pages.</summary>
internal static class Links
{
    /// <summary>Website with the phone app and PC app downloads.</summary>
    public const string Website = "https://bigyancodes.github.io/lazytap/";

    public static void Open(string url)
    {
        try
        {
            using var _ = Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
        }
        catch (Exception ex) when (ex is Win32Exception or InvalidOperationException)
        {
            Log.Warn($"Couldn't open {url}: {ex.Message}");
        }
    }
}
