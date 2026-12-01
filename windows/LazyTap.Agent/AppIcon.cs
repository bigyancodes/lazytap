using System.Drawing.Drawing2D;

namespace LazyTap.Agent;

/// <summary>Placeholder logo drawn in code: a purple circle with a white "tap" ripple.</summary>
internal static class AppIcon
{
    private static Icon? _icon;

    public static Icon Get()
    {
        if (_icon is not null) return _icon;

        using var bitmap = new Bitmap(32, 32);
        using (var g = Graphics.FromImage(bitmap))
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.Clear(Color.Transparent);
            using var background = new SolidBrush(Color.FromArgb(0x6C, 0x4D, 0xF6));
            g.FillEllipse(background, 1, 1, 30, 30);
            using var ring = new Pen(Color.FromArgb(190, Color.White), 2f);
            g.DrawEllipse(ring, 8, 8, 16, 16);
            g.FillEllipse(Brushes.White, 12, 12, 8, 8);
        }
        _icon = Icon.FromHandle(bitmap.GetHicon());
        return _icon;
    }
}
