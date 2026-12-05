using System.Diagnostics;
using System.Net.Sockets;
using System.Text;

namespace LazyTap.Agent;

/// <summary>The agent's tray icon, menu and windows. Runs the network server in the background.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private readonly AgentIdentity _identity;
    private readonly DeviceStore _devices = new();
    private readonly PairingService _pairing = new();
    private readonly AgentServer _server;
    private readonly CancellationTokenSource _cts = new();

    private readonly Control _ui;              // used to run code on the UI thread
    private readonly NotifyIcon _tray;
    private readonly ToolStripMenuItem _status;
    private PairingForm? _pairingForm;
    private DevicesForm? _devicesForm;
    private int _connectedPhones;

    public TrayApp()
    {
        _ui = new Control();
        _ = _ui.Handle; // create the window handle now so BeginInvoke works from any thread

        _identity = AgentIdentity.LoadOrCreate();
        _server = new AgentServer(_identity, _devices, _pairing);

        _status = new ToolStripMenuItem("Starting…") { Enabled = false };
        var autostart = new ToolStripMenuItem("Start with Windows") { CheckOnClick = true, Checked = Autostart.IsEnabled };
        autostart.CheckedChanged += (_, _) => Autostart.Set(autostart.Checked);
        var allowScreen = new ToolStripMenuItem("Allow phones to view the screen")
        {
            CheckOnClick = true,
            Checked = AgentSettings.AllowScreenView,
        };
        var hdCovers = new ToolStripMenuItem("Sharper album covers")
        {
            CheckOnClick = true,
            Checked = AgentSettings.HdCovers,
            ToolTipText = "Finds a sharper cover for the song that's playing (looks up its title and artist on Apple's music search).",
        };
        hdCovers.CheckedChanged += (_, _) =>
        {
            AgentSettings.HdCovers = hdCovers.Checked;
            Log.Info($"Sharper album covers {(hdCovers.Checked ? "on" : "off")}");
        };
        allowScreen.CheckedChanged += (_, _) =>
        {
            AgentSettings.AllowScreenView = allowScreen.Checked;
            Log.Info($"Screen viewing {(allowScreen.Checked ? "allowed" : "turned off")}");
        };

        var menu = new ContextMenuStrip();
        menu.Items.Add(_status);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Pair new phone…", null, (_, _) => ShowPairing());
        menu.Items.Add("Paired phones…", null, (_, _) => ShowDevices());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(autostart);
        menu.Items.Add(allowScreen);
        menu.Items.Add(hdCovers);
        menu.Items.Add("Get the phone app…", null, (_, _) => Links.Open(Links.Website));
        menu.Items.Add("Open log", null, (_, _) => OpenLog());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Quit LazyTap", null, (_, _) => ExitThread());

        _tray = new NotifyIcon
        {
            Icon = AppIcon.Tray(),
            Text = "LazyTap Agent",
            ContextMenuStrip = menu,
            Visible = true,
        };
        _tray.DoubleClick += (_, _) => ShowPairing();

        _server.ConnectionChanged += (name, connected) => Post(() => OnConnectionChanged(name, connected));
        _server.ScreenViewChanged += (name, viewing) => Post(() =>
        {
            // Always tell the person at the PC when their screen is being watched.
            if (viewing) Notify("📺 Screen is being viewed", $"{name} is viewing this screen. Turn it off any time in the LazyTap menu.");
            _tray.Text = viewing ? "LazyTap Agent: screen is being viewed" : "LazyTap Agent";
        });
        _pairing.Paired += name => Post(() =>
        {
            _pairingForm?.Close();
            Notify("Phone paired 🎉", $"{name} can now control this PC.");
        });

        UpdateStatus();
        _ = RunServerAsync();

        if (_devices.All.Count == 0) ShowPairing();
        else Notify("LazyTap is running", "Open LazyTap on your phone to connect.");
    }

    private async Task RunServerAsync()
    {
        try
        {
            await Task.Run(() => _server.RunAsync(_cts.Token));
        }
        catch (SocketException ex) when (ex.SocketErrorCode == SocketError.AddressAlreadyInUse)
        {
            Log.Error("Ports 47800-47802 are already in use.");
            Post(() =>
            {
                MessageBox.Show(
                    "LazyTap can't start because its network ports (47800–47802) are in use.\n" +
                    "Close any other LazyTap Agent (including an old v0.1 console window) and try again.",
                    "LazyTap", MessageBoxButtons.OK, MessageBoxIcon.Error);
                ExitThread();
            });
        }
        catch (Exception ex)
        {
            Log.Error($"Server stopped: {ex}");
            Post(() => Notify("LazyTap stopped working", ex.Message));
        }
    }

    // ---------- Pairing ----------

    private (string Link, DateTime ExpiresUtc) NewPairingLink()
    {
        var (code, expiresUtc) = _pairing.NewCode();
        var hosts = string.Join(",", Util.LocalIPv4Addresses().Select(a => a.Ip));
        var name = Util.Base64Url(Encoding.UTF8.GetBytes(Environment.MachineName));
        var link = $"lazytap://pair?v=2&h={hosts}&p={AgentServer.TcpPort}&f={_identity.Fingerprint}&c={code}&n={name}";
        return (link, expiresUtc);
    }

    private void ShowPairing()
    {
        if (_pairingForm is { IsDisposed: false })
        {
            _pairingForm.Activate();
            return;
        }
        _pairingForm = new PairingForm(NewPairingLink, _pairing.Cancel);
        _pairingForm.FormClosed += (_, _) => _pairingForm = null;
        _pairingForm.Show();
        _pairingForm.Activate();
    }

    private void ShowDevices()
    {
        if (_devicesForm is { IsDisposed: false })
        {
            _devicesForm.Activate();
            return;
        }
        _devicesForm = new DevicesForm(_devices);
        _devicesForm.FormClosed += (_, _) => _devicesForm = null;
        _devicesForm.Show();
        _devicesForm.Activate();
    }

    // ---------- Status ----------

    private void OnConnectionChanged(string name, bool connected)
    {
        _connectedPhones = Math.Max(0, _connectedPhones + (connected ? 1 : -1));
        UpdateStatus();
        Notify(connected ? "Phone connected" : "Phone disconnected", name);
    }

    private void UpdateStatus()
    {
        var text = _connectedPhones switch
        {
            0 => "waiting for your phone",
            1 => "1 phone connected",
            var n => $"{n} phones connected",
        };
        _status.Text = $"LazyTap · {text}";
        _tray.Text = $"LazyTap · {text}";
    }

    private void Notify(string title, string text) =>
        _tray.ShowBalloonTip(3000, title, text, ToolTipIcon.Info);

    private static void OpenLog()
    {
        if (!File.Exists(AppPaths.LogFile)) Log.Info("Log opened.");
        Process.Start(new ProcessStartInfo(AppPaths.LogFile) { UseShellExecute = true });
    }

    private void Post(Action action)
    {
        if (!_ui.IsDisposed) _ui.BeginInvoke(action);
    }

    protected override void ExitThreadCore()
    {
        _cts.Cancel();
        _pairingForm?.Close();
        _devicesForm?.Close();
        _tray.Visible = false;
        _tray.Dispose();
        _ui.Dispose();
        base.ExitThreadCore();
    }
}
