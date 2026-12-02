using System.Reflection;

namespace LazyTap.Agent;

/// <summary>The LazyTap logo (Assets/lazytap.ico and Assets/wordmark.png, embedded in the exe).</summary>
internal static class AppIcon
{
    private static Icon? _icon;
    private static Icon? _trayIcon;
    private static Image? _wordmark;

    /// <summary>Full multi-size icon, for window title bars and the taskbar.</summary>
    public static Icon Get()
    {
        if (_icon is not null) return _icon;
        using var stream = Open("lazytap.ico");
        _icon = stream is null ? SystemIcons.Application : new Icon(stream);
        return _icon;
    }

    /// <summary>The small size Windows uses in the notification area, picked for the current DPI.</summary>
    public static Icon Tray()
    {
        if (_trayIcon is not null) return _trayIcon;
        using var stream = Open("lazytap.ico");
        _trayIcon = stream is null ? SystemIcons.Application : new Icon(stream, SystemInformation.SmallIconSize);
        return _trayIcon;
    }

    /// <summary>The "LazyTap" logo with the chair, or null if it's missing.</summary>
    public static Image? Wordmark()
    {
        if (_wordmark is not null) return _wordmark;
        using var stream = Open("wordmark.png");
        if (stream is null) return null;
        using var image = Image.FromStream(stream);
        _wordmark = new Bitmap(image); // copy, so the stream can be closed
        return _wordmark;
    }

    private static Stream? Open(string name) =>
        Assembly.GetExecutingAssembly().GetManifestResourceStream($"LazyTap.Agent.Assets.{name}");
}
