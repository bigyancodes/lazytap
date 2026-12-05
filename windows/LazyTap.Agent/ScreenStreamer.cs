using System.Drawing.Imaging;
using System.Globalization;
using System.Runtime.InteropServices;
using static LazyTap.Agent.Native;

namespace LazyTap.Agent;

/// <summary>
/// Streams one monitor to one phone ("Screen" tab).
///
/// Lightweight by design:
/// - captures and scales in one GDI call (StretchBlt, halftone) straight to the phone's size;
/// - skips frames when nothing changed (a static screen costs almost nothing);
/// - at most <see cref="MaxInFlight"/> frames are on their way: the phone acknowledges each one, so a
///   slow Wi-Fi or Bluetooth link lowers the frame rate instead of building up delay;
/// - the mouse pointer is sent separately (~30 times a second, a few bytes) so it feels instant
///   even when frames are slower;
/// - runs only while the phone has the Screen tab open;
/// - "sharpen when still": once the screen stops changing, one extra high-quality, full-size picture
///   is sent, so text becomes crisp to read while moving things stay fast.
/// </summary>
internal sealed class ScreenStreamer : IDisposable
{
    /// <param name="Monitor">0 = main monitor, then left to right.</param>
    /// <param name="MaxWidth">Frames are scaled down to at most this many pixels wide.</param>
    /// <param name="Quality">JPEG quality 20–90.</param>
    /// <param name="Fps">Most frames per second (1–30).</param>
    /// <param name="Sharpen">Send one crisp picture when the screen stops changing.</param>
    public sealed record Options(int Monitor, int MaxWidth, int Quality, int Fps, bool Sharpen)
    {
        public static readonly Options Default = new(0, 1280, 60, 15, true);

        /// <summary>
        /// "START &lt;monitor&gt; &lt;maxWidth&gt; &lt;quality&gt; &lt;fps&gt; [sharpen 0/1]" (missing values use the defaults).
        /// </summary>
        public static Options Parse(string[] parts)
        {
            int Get(int i, int fallback) => parts.Length > i && int.TryParse(parts[i], out var v) ? v : fallback;
            return new Options(
                Monitor: Math.Max(0, Get(1, Default.Monitor)),
                MaxWidth: Math.Clamp(Get(2, Default.MaxWidth), 320, MaxCaptureWidth),
                Quality: Math.Clamp(Get(3, Default.Quality), 20, 95),
                Fps: Math.Clamp(Get(4, Default.Fps), 1, 30),
                Sharpen: Get(5, 1) != 0);
        }
    }

    /// <summary>Largest picture ever sent (wider monitors are scaled down to this).</summary>
    private const int MaxCaptureWidth = 2560;
    /// <summary>The screen must be still this long before the crisp picture is sent.</summary>
    private const long SharpenAfterMs = 350;
    private const int SharpenQuality = 92;

    private const int MaxInFlightFast = 2;
    private const int MaxInFlightSlow = 1;       // Bluetooth: one picture at a time
    private static readonly TimeSpan StallLimit = TimeSpan.FromSeconds(15);
    private const int TickMs = 33;               // pointer updates ~30 times a second
    private const long LostAckMs = 3_000;        // stop waiting for an acknowledgement after this

    private static readonly ImageCodecInfo JpegCodec =
        ImageCodecInfo.GetImageEncoders().First(c => c.FormatID == ImageFormat.Jpeg.Guid);

    private readonly Func<string, Task> _send;
    private readonly Action _closeConnection;
    private readonly bool _slowLink;
    private readonly int _maxInFlight;
    private readonly AutoResetEvent _wake = new(false);
    private readonly object _gate = new();
    private Options _options = Options.Default;
    private Thread? _thread;
    private volatile bool _running;
    private volatile bool _forceFrame;
    private int _inFlight;
    private long _lastAckAt;

    /// <param name="send">Writes one line to the phone.</param>
    /// <param name="closeConnection">Drops the connection if a write gets stuck (dead link).</param>
    /// <param name="slowLink">Bluetooth: smaller pictures, one at a time.</param>
    public ScreenStreamer(Func<string, Task> send, Action closeConnection, bool slowLink)
    {
        _send = send;
        _closeConnection = closeConnection;
        _slowLink = slowLink;
        _maxInFlight = slowLink ? MaxInFlightSlow : MaxInFlightFast;
    }

    public bool IsRunning => _running;

    /// <summary>Starts streaming, or changes the options of a running stream (sends a fresh frame).</summary>
    public void Start(Options options)
    {
        if (_slowLink)
        {
            // Bluetooth moves roughly 20–100 KB/s: keep pictures small whatever the phone asked for.
            options = options with
            {
                MaxWidth = Math.Min(options.MaxWidth, 640),
                Quality = Math.Min(options.Quality, 45),
                Fps = Math.Min(options.Fps, 5),
                Sharpen = false,
            };
        }
        lock (_gate)
        {
            _options = options;
            _forceFrame = true;
            Interlocked.Exchange(ref _inFlight, 0);
            if (!_running)
            {
                _running = true;
                _thread = new Thread(Run) { IsBackground = true, Name = "LazyTap screen", Priority = ThreadPriority.BelowNormal };
                _thread.Start();
            }
        }
        _wake.Set();
    }

    public void Stop()
    {
        _running = false;
        _wake.Set();
    }

    /// <summary>The phone has shown a frame: the next one may go.</summary>
    public void Acknowledge()
    {
        if (Interlocked.Decrement(ref _inFlight) < 0) Interlocked.Exchange(ref _inFlight, 0);
        Interlocked.Exchange(ref _lastAckAt, Environment.TickCount64);
        _wake.Set();
    }

    public void Dispose()
    {
        Stop();
        _thread?.Join(1_000);
        _wake.Dispose();
    }

    // ---------- Capture loop (its own thread) ----------

    private void Run()
    {
        uint frameId = 0;
        int lastHash = 0;
        long nextFrameAt = 0;
        string lastCursor = "";
        byte[] hashBuffer = [];
        long lastChangeAt = 0;   // when the screen last changed (0 = nothing sent yet)
        bool sharpSent = false;  // the crisp picture for the current still screen has gone
        using var jpeg = new MemoryStream();

        try
        {
            while (_running)
            {
                var options = _options;
                var now = Environment.TickCount64;
                var monitors = ScreenGeometry.Monitors();
                var index = Math.Clamp(options.Monitor, 0, monitors.Count - 1);
                var monitor = monitors[index];

                // A phone that stopped acknowledging (e.g. it was busy) shouldn't freeze the stream.
                if (Volatile.Read(ref _inFlight) > 0 && now - Interlocked.Read(ref _lastAckAt) > LostAckMs)
                {
                    Interlocked.Exchange(ref _inFlight, 0);
                }

                if (now >= nextFrameAt && Volatile.Read(ref _inFlight) < _maxInFlight)
                {
                    nextFrameAt = now + 1000 / options.Fps;
                    using var frame = Capture(monitor, options.MaxWidth);
                    var hash = Fingerprint(frame, ref hashBuffer);
                    if (hash != lastHash || _forceFrame)
                    {
                        _forceFrame = false;
                        lastHash = hash;
                        lastChangeAt = now;
                        sharpSent = false;
                        frameId++;
                        var sendStarted = Environment.TickCount64;
                        SendFrame(frame, jpeg, options.Quality, frameId, index, monitors.Count, now);
                        if (frameId == 1)
                        {
                            Log.Info($"Screen: first picture sent ({frame.Width}×{frame.Height}, {jpeg.Length / 1024} KB, " +
                                     $"{Environment.TickCount64 - sendStarted} ms to send)");
                        }
                    }
                    else if (!sharpSent && lastChangeAt > 0 && options.Sharpen && NeedsSharpening(options, monitor) &&
                             now - lastChangeAt >= SharpenAfterMs && Volatile.Read(ref _inFlight) == 0)
                    {
                        // The screen is still and the link is idle: send one crisp, full-size picture so
                        // small text is easy to read. The next change goes back to fast pictures.
                        sharpSent = true;
                        using var sharp = Capture(monitor, MaxCaptureWidth);
                        frameId++;
                        SendFrame(sharp, jpeg, SharpenQuality, frameId, index, monitors.Count, now);
                    }
                }

                // Pointer position, relative to the monitor being viewed ("-1 -1" = on another monitor).
                var cursor = CursorLine(monitor);
                if (cursor != lastCursor)
                {
                    lastCursor = cursor;
                    Send(cursor);
                }

                _wake.WaitOne(TickMs);
            }
        }
        catch (Exception ex) when (ex is IOException or ObjectDisposedException or OperationCanceledException or AggregateException)
        {
            // The phone disconnected.
        }
        catch (Exception ex)
        {
            Log.Warn($"Screen viewing stopped: {ex.Message}");
        }
        finally
        {
            _running = false;
            Log.Info($"Screen: stopped after {frameId} picture(s).");
        }
    }

    /// <summary>
    /// True when a crisp picture would look better than the normal ones (not already full size
    /// and near-top quality).
    /// </summary>
    private static bool NeedsSharpening(Options options, MonitorRect monitor) =>
        options.MaxWidth < Math.Min(monitor.Width, MaxCaptureWidth) || options.Quality < SharpenQuality - 4;

    private void SendFrame(Bitmap frame, MemoryStream jpeg, int quality, uint frameId, int monitorIndex, int monitorCount, long now)
    {
        jpeg.SetLength(0);
        Encode(frame, jpeg, quality);
        Interlocked.Increment(ref _inFlight);
        if (Volatile.Read(ref _inFlight) == 1) Interlocked.Exchange(ref _lastAckAt, now);
        var data = Convert.ToBase64String(jpeg.GetBuffer(), 0, (int)jpeg.Length);
        Send($"FRAME {frameId} {monitorIndex} {monitorCount} {frame.Width} {frame.Height} {data}");
    }

    private void Send(string line)
    {
        if (!_running) return;
        // Run the write separately: over Bluetooth, Windows can block inside the write call itself,
        // and the time limit below must still work then.
        var write = Task.Run(() => _send(line));
        if (!write.Wait(StallLimit))
        {
            // The phone stopped reading (gone, or the link died): drop the connection so it can reconnect.
            Log.Warn("Screen viewing: the phone stopped receiving; closing the connection.");
            _running = false;
            try
            {
                _closeConnection();
            }
            catch (Exception ex)
            {
                Log.Warn($"Couldn't close the stuck connection: {ex.Message}");
            }
            throw new IOException("Stalled.");
        }
        write.GetAwaiter().GetResult(); // surface a failed write
    }

    private static string CursorLine(MonitorRect monitor)
    {
        if (!GetCursorPos(out var p)) return "CURSOR -1 -1";
        var inside = p.X >= monitor.X && p.X < monitor.X + monitor.Width &&
                     p.Y >= monitor.Y && p.Y < monitor.Y + monitor.Height;
        if (!inside) return "CURSOR -1 -1";
        var x = (p.X - monitor.X) / (double)monitor.Width;
        var y = (p.Y - monitor.Y) / (double)monitor.Height;
        return string.Create(CultureInfo.InvariantCulture, $"CURSOR {x:0.0000} {y:0.0000}");
    }

    /// <summary>Copies the monitor and scales it to <paramref name="maxWidth"/> in one GDI call.</summary>
    private static Bitmap Capture(MonitorRect monitor, int maxWidth)
    {
        var scale = Math.Min(1.0, maxWidth / (double)monitor.Width);
        var width = Math.Max(1, (int)Math.Round(monitor.Width * scale));
        var height = Math.Max(1, (int)Math.Round(monitor.Height * scale));

        var screenDc = GetDC(IntPtr.Zero);
        var memoryDc = CreateCompatibleDC(screenDc);
        var bitmap = CreateCompatibleBitmap(screenDc, width, height);
        var previous = SelectObject(memoryDc, bitmap);
        try
        {
            SetStretchBltMode(memoryDc, HALFTONE);
            SetBrushOrgEx(memoryDc, 0, 0, IntPtr.Zero);
            StretchBlt(memoryDc, 0, 0, width, height,
                screenDc, monitor.X, monitor.Y, monitor.Width, monitor.Height, SRCCOPY);
            SelectObject(memoryDc, previous);
            return Image.FromHbitmap(bitmap);
        }
        finally
        {
            DeleteObject(bitmap);
            DeleteDC(memoryDc);
            ReleaseDC(IntPtr.Zero, screenDc);
        }
    }

    /// <summary>A fast hash of the pixels, to skip frames that didn't change.</summary>
    private static int Fingerprint(Bitmap frame, ref byte[] buffer)
    {
        var rect = new Rectangle(0, 0, frame.Width, frame.Height);
        var data = frame.LockBits(rect, ImageLockMode.ReadOnly, PixelFormat.Format32bppRgb);
        try
        {
            // Copy row by row: Windows bitmaps are often stored bottom-up (negative Stride). Scan0 then
            // points at the top row, which sits at the END of the memory block, so copying one big
            // block forward from Scan0 reads past the image and crashes the whole app (the v1.1 crash).
            var rowBytes = frame.Width * 4;
            var length = rowBytes * frame.Height;
            if (buffer.Length < length) buffer = new byte[length];
            for (var y = 0; y < data.Height; y++)
            {
                var row = IntPtr.Add(data.Scan0, y * data.Stride);
                Marshal.Copy(row, buffer, y * rowBytes, rowBytes);
            }
            var hash = new HashCode();
            hash.AddBytes(buffer.AsSpan(0, length));
            return hash.ToHashCode();
        }
        finally
        {
            frame.UnlockBits(data);
        }
    }

    private static void Encode(Bitmap frame, Stream output, int quality)
    {
        using var parameters = new EncoderParameters(1);
        parameters.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, (long)quality);
        frame.Save(output, JpegCodec, parameters);
    }
}
