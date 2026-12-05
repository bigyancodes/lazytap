using System.Globalization;
using System.Text;
using System.Text.Json;

namespace LazyTap.Agent;

/// <summary>
/// "Sharper album covers" (tray menu, on by default).
///
/// Many music apps give Windows only a ~300 px cover, which looks soft on the phone's big Media
/// card. When this is switched on, the song's title and artist are looked up in Apple's free
/// iTunes Search API and a 600 px cover is downloaded instead.
///
/// - Only the title and artist are sent, only when the song changes, and only while switched on.
/// - Turned off in the tray menu, nothing is ever looked up online.
/// - Both the artist and the title must match, so a wrong cover is very unlikely; with no good
///   match, the normal cover from Windows is used.
/// - Covers are kept in memory only (the last <see cref="CacheSize"/> songs), never saved to disk.
/// </summary>
internal static class CoverLookup
{
    private const int CacheSize = 30;
    private const int CoverSize = 600;
    private const int MaxCoverBytes = 1_500_000;
    private static readonly TimeSpan LookupTimeout = TimeSpan.FromSeconds(6);

    private static readonly HttpClient Http = CreateClient();
    private static readonly object Gate = new();
    // Song → cover (null = looked up, nothing found). Oldest first, for a tiny LRU cache.
    private static readonly LinkedList<(string Key, byte[]? Cover)> Cache = new();

    /// <summary>A 600 px JPEG cover for this song, or null if none was found (or the lookup failed).</summary>
    public static async Task<byte[]?> FindAsync(string title, string artist, string album, CancellationToken ct = default)
    {
        title = title.Trim();
        artist = CleanArtist(artist);
        if (title.Length == 0 || artist.Length == 0) return null;

        // Music videos are often titled "Artist - Song (Official Video)": keep just the song.
        var dash = title.IndexOf(" - ", StringComparison.Ordinal);
        if (dash > 0 && SameText(Normalize(title[..dash]), Normalize(artist))) title = title[(dash + 3)..].Trim();

        var key = $"{Normalize(artist)}|{Normalize(title)}";
        lock (Gate)
        {
            for (var node = Cache.First; node is not null; node = node.Next)
            {
                if (node.Value.Key != key) continue;
                Cache.Remove(node);
                Cache.AddLast(node); // most recently used
                return node.Value.Cover;
            }
        }

        byte[]? cover = null;
        try
        {
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
            timeout.CancelAfter(LookupTimeout);
            var url = await FindCoverUrlAsync(title, artist, album, timeout.Token);
            if (url is not null) cover = await DownloadAsync(url, timeout.Token);
        }
        catch (Exception ex) when (ex is HttpRequestException or TaskCanceledException or OperationCanceledException
                                       or JsonException or InvalidOperationException or IOException)
        {
            Log.Info($"Sharper cover lookup failed: {ex.Message}");
            return null; // don't cache failures: the next song change can try again
        }

        lock (Gate)
        {
            Cache.AddLast((key, cover));
            while (Cache.Count > CacheSize) Cache.RemoveFirst();
        }
        Log.Info(cover is null
            ? "Sharper cover: no good match, using the app's own cover."
            : $"Sharper cover: found ({cover.Length / 1024} KB).");
        return cover;
    }

    private static async Task<string?> FindCoverUrlAsync(string title, string artist, string album, CancellationToken ct)
    {
        var term = Uri.EscapeDataString($"{artist} {StripExtras(title)}");
        var url = $"https://itunes.apple.com/search?media=music&entity=song&limit=10&term={term}";
        using var response = await Http.GetAsync(url, ct);
        if (!response.IsSuccessStatusCode) return null;
        await using var stream = await response.Content.ReadAsStreamAsync(ct);
        using var json = await JsonDocument.ParseAsync(stream, cancellationToken: ct);
        if (!json.RootElement.TryGetProperty("results", out var results)) return null;

        var wantArtist = Normalize(artist);
        var wantTitle = Normalize(StripExtras(title));
        var wantAlbum = Normalize(album);
        string? best = null;
        var bestScore = 0;

        foreach (var item in results.EnumerateArray())
        {
            var art = item.TryGetProperty("artworkUrl100", out var a) ? a.GetString() : null;
            if (string.IsNullOrEmpty(art)) continue;
            var gotArtist = Normalize(item.TryGetProperty("artistName", out var n) ? n.GetString() ?? "" : "");
            var gotTitle = Normalize(StripExtras(item.TryGetProperty("trackName", out var t) ? t.GetString() ?? "" : ""));
            var gotAlbum = Normalize(item.TryGetProperty("collectionName", out var c) ? c.GetString() ?? "" : "");

            // Both must match, or we'd rather keep the app's own (smaller) cover.
            if (!SameText(gotArtist, wantArtist) || !SameText(gotTitle, wantTitle)) continue;

            var score = 1;
            if (gotTitle == wantTitle) score += 2;
            if (gotArtist == wantArtist) score += 2;
            if (wantAlbum.Length > 0 && gotAlbum == wantAlbum) score += 3;
            if (score > bestScore)
            {
                bestScore = score;
                best = art;
            }
        }

        // "…/100x100bb.jpg" → "…/600x600bb.jpg": same picture, bigger size.
        return best?.Replace("100x100bb", $"{CoverSize}x{CoverSize}bb", StringComparison.Ordinal);
    }

    private static async Task<byte[]?> DownloadAsync(string url, CancellationToken ct)
    {
        if (!Uri.TryCreate(url, UriKind.Absolute, out var uri) || uri.Scheme != Uri.UriSchemeHttps) return null;
        using var response = await Http.GetAsync(uri, HttpCompletionOption.ResponseHeadersRead, ct);
        if (!response.IsSuccessStatusCode) return null;
        if (response.Content.Headers.ContentLength is > MaxCoverBytes) return null;
        var bytes = await response.Content.ReadAsByteArrayAsync(ct);
        return bytes.Length is > 0 and <= MaxCoverBytes ? bytes : null;
    }

    /// <summary>One text contains the other (handles "feat. …", "Remastered" and similar extras).</summary>
    private static bool SameText(string a, string b) =>
        a.Length > 0 && b.Length > 0 && (a == b || (Math.Min(a.Length, b.Length) >= 3 && (a.Contains(b) || b.Contains(a))));

    /// <summary>YouTube channel names like "AdeleVEVO" or "Adele - Topic" → "Adele".</summary>
    private static string CleanArtist(string artist)
    {
        artist = artist.Trim();
        foreach (var suffix in new[] { " - Topic", "VEVO", "Official" })
        {
            if (artist.EndsWith(suffix, StringComparison.OrdinalIgnoreCase)) artist = artist[..^suffix.Length].Trim();
        }
        return artist;
    }

    /// <summary>Drops "(feat. …)", "[Official Video]", " - Remastered 2011" and the like.</summary>
    private static string StripExtras(string title)
    {
        var cut = title.IndexOfAny(['(', '[']);
        if (cut > 0) title = title[..cut];
        var dash = title.IndexOf(" - ", StringComparison.Ordinal);
        if (dash > 0) title = title[..dash];
        return title.Trim();
    }

    /// <summary>Lower case, no accents, letters and digits only.</summary>
    private static string Normalize(string text)
    {
        var decomposed = text.Normalize(NormalizationForm.FormD);
        var builder = new StringBuilder(decomposed.Length);
        foreach (var ch in decomposed)
        {
            if (CharUnicodeInfo.GetUnicodeCategory(ch) == UnicodeCategory.NonSpacingMark) continue;
            if (char.IsLetterOrDigit(ch)) builder.Append(char.ToLowerInvariant(ch));
        }
        return builder.ToString();
    }

    private static HttpClient CreateClient()
    {
        var client = new HttpClient { Timeout = LookupTimeout };
        client.DefaultRequestHeaders.UserAgent.ParseAdd($"LazyTap/{typeof(CoverLookup).Assembly.GetName().Version}");
        return client;
    }
}
