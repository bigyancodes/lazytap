using Microsoft.Win32;

namespace LazyTap.Agent;

/// <summary>Small settings saved for this Windows user (HKCU\Software\LazyTap).</summary>
internal static class AgentSettings
{
    private const string KeyPath = @"Software\LazyTap";

    /// <summary>Paired phones may view this PC's screen (on by default; tray menu switch).</summary>
    public static bool AllowScreenView
    {
        get => ReadInt("AllowScreenView", 1) != 0;
        set => WriteInt("AllowScreenView", value ? 1 : 0);
    }

    private static bool? _hdCovers;

    /// <summary>
    /// Sharper album covers: when a song changes, look up a 600 px cover online (Apple's iTunes
    /// Search, sends the song's title and artist). On by default; can be switched off in the tray menu.
    /// </summary>
    public static bool HdCovers
    {
        get => _hdCovers ??= ReadInt("HdCovers", 1) != 0;
        set
        {
            _hdCovers = value;
            WriteInt("HdCovers", value ? 1 : 0);
        }
    }

    private static int ReadInt(string name, int fallback)
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(KeyPath);
            return key?.GetValue(name) is int value ? value : fallback;
        }
        catch (Exception ex) when (ex is System.Security.SecurityException or UnauthorizedAccessException or IOException)
        {
            return fallback;
        }
    }

    private static void WriteInt(string name, int value)
    {
        try
        {
            using var key = Registry.CurrentUser.CreateSubKey(KeyPath);
            key.SetValue(name, value, RegistryValueKind.DWord);
        }
        catch (Exception ex) when (ex is System.Security.SecurityException or UnauthorizedAccessException or IOException)
        {
            Log.Warn($"Couldn't save setting {name}: {ex.Message}");
        }
    }
}
