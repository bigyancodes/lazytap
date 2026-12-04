using QRCoder;

namespace LazyTap.Agent;

/// <summary>Shows a one-time QR code that the phone scans to pair.</summary>
internal sealed class PairingForm : Form
{
    private readonly Func<(string Link, DateTime ExpiresUtc)> _newLink;
    private readonly Action _onClosed;
    private readonly PictureBox _qr;
    private readonly Label _expiry;
    private readonly System.Windows.Forms.Timer _timer;
    private string _link = "";
    private DateTime _expiresUtc;

    public PairingForm(Func<(string Link, DateTime ExpiresUtc)> newLink, Action onClosed)
    {
        _newLink = newLink;
        _onClosed = onClosed;

        AutoScaleDimensions = new SizeF(96F, 96F);
        AutoScaleMode = AutoScaleMode.Dpi;
        Text = "Pair a phone · LazyTap";
        Icon = AppIcon.Get();
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(420, 680);
        BackColor = Color.White;
        Font = new Font("Segoe UI", 10f);

        var logo = new PictureBox
        {
            Image = AppIcon.Wordmark(),
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(110, 16),
            Size = new Size(200, 44),
        };

        var title = new Label
        {
            Text = "Pair your phone",
            Font = new Font("Segoe UI Semibold", 18f),
            ForeColor = Color.FromArgb(0x8A, 0x16, 0xF0),
            TextAlign = ContentAlignment.MiddleCenter,
            Location = new Point(20, 72),
            Size = new Size(380, 40),
        };

        var steps = new Label
        {
            Text = "Open LazyTap on your phone, tap \"Scan QR code\"\nand point the camera at this code.",
            TextAlign = ContentAlignment.MiddleCenter,
            Location = new Point(20, 116),
            Size = new Size(380, 48),
        };

        _qr = new PictureBox
        {
            Location = new Point(50, 172),
            Size = new Size(320, 320),
            SizeMode = PictureBoxSizeMode.Zoom,
        };

        _expiry = new Label
        {
            ForeColor = Color.DimGray,
            TextAlign = ContentAlignment.MiddleCenter,
            Location = new Point(20, 500),
            Size = new Size(380, 24),
        };

        var copy = new Button
        {
            Text = "Copy pairing link",
            Location = new Point(110, 532),
            Size = new Size(200, 36),
        };
        copy.Click += (_, _) =>
        {
            Clipboard.SetText(_link);
            copy.Text = "Copied ✓";
        };

        var note = new Label
        {
            Text = "No camera? Copy the link, send it to your phone yourself,\nand use \"Paste pairing link\" in the app. Each code works once.",
            ForeColor = Color.DimGray,
            Font = new Font("Segoe UI", 8.5f),
            TextAlign = ContentAlignment.MiddleCenter,
            Location = new Point(20, 580),
            Size = new Size(380, 48),
        };

        var getApp = new LinkLabel
        {
            Text = "Don't have LazyTap on your phone yet? Get it here",
            Font = new Font("Segoe UI", 9f),
            TextAlign = ContentAlignment.MiddleCenter,
            LinkColor = Color.FromArgb(0x8A, 0x16, 0xF0),
            Location = new Point(20, 634),
            Size = new Size(380, 24),
        };
        getApp.LinkClicked += (_, _) => Links.Open(Links.Website);

        Controls.AddRange([logo, title, steps, _qr, _expiry, copy, note, getApp]);

        _timer = new System.Windows.Forms.Timer { Interval = 1000 };
        _timer.Tick += (_, _) => UpdateExpiry();

        Load += (_, _) =>
        {
            RefreshCode();
            _timer.Start();
        };
        FormClosed += (_, _) =>
        {
            _timer.Stop();
            _timer.Dispose();
            _qr.Image?.Dispose();
            _onClosed();
        };
    }

    private void RefreshCode()
    {
        (_link, _expiresUtc) = _newLink();

        using var generator = new QRCodeGenerator();
        using var data = generator.CreateQrCode(_link, QRCodeGenerator.ECCLevel.M);
        var png = new PngByteQRCode(data).GetGraphic(10);
        using var stream = new MemoryStream(png);
        using var decoded = Image.FromStream(stream);

        var old = _qr.Image;
        _qr.Image = new Bitmap(decoded);
        old?.Dispose();
        UpdateExpiry();
    }

    private void UpdateExpiry()
    {
        var left = _expiresUtc - DateTime.UtcNow;
        if (left <= TimeSpan.Zero)
        {
            RefreshCode(); // expired: show a fresh code automatically
            return;
        }
        _expiry.Text = $"This code works once and expires in {left:m\\:ss}";
    }
}
