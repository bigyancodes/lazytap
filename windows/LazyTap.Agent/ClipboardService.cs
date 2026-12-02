namespace LazyTap.Agent;

/// <summary>The PC's clipboard (text only). Windows needs an STA thread for this.</summary>
internal static class ClipboardService
{
    /// <summary>Phones can send at most this much text at once.</summary>
    public const int MaxChars = 100_000;

    public static void SetText(string text)
    {
        if (string.IsNullOrEmpty(text)) return;
        if (text.Length > MaxChars) text = text[..MaxChars];
        RunSta(() => Clipboard.SetText(text));
    }

    public static string? GetText()
    {
        string? result = null;
        RunSta(() => result = Clipboard.ContainsText() ? Clipboard.GetText() : null);
        if (result is not null && result.Length > MaxChars) result = result[..MaxChars];
        return result;
    }

    private static void RunSta(Action action)
    {
        Exception? error = null;
        var thread = new Thread(() =>
        {
            try
            {
                action();
            }
            catch (Exception ex)
            {
                error = ex; // e.g. another app is holding the clipboard
            }
        });
        thread.SetApartmentState(ApartmentState.STA);
        thread.IsBackground = true;
        thread.Start();
        if (!thread.Join(TimeSpan.FromSeconds(3))) Log.Warn("Clipboard: timed out.");
        if (error is not null) Log.Warn($"Clipboard: {error.Message}");
    }
}
