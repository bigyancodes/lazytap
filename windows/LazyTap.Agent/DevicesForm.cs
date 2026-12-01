namespace LazyTap.Agent;

/// <summary>Lists paired phones and lets you remove (un-pair) them.</summary>
internal sealed class DevicesForm : Form
{
    private readonly DeviceStore _store;
    private readonly ListView _list;

    public DevicesForm(DeviceStore store)
    {
        _store = store;

        AutoScaleDimensions = new SizeF(96F, 96F);
        AutoScaleMode = AutoScaleMode.Dpi;
        Text = "Paired phones · LazyTap";
        Icon = AppIcon.Get();
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(480, 330);
        Font = new Font("Segoe UI", 10f);

        _list = new ListView
        {
            View = View.Details,
            FullRowSelect = true,
            MultiSelect = true,
            Location = new Point(12, 12),
            Size = new Size(456, 260),
        };
        _list.Columns.Add("Phone", 190);
        _list.Columns.Add("Paired", 120);
        _list.Columns.Add("Last seen", 130);

        var remove = new Button { Text = "Remove selected", Location = new Point(12, 284), Size = new Size(170, 34) };
        remove.Click += (_, _) => RemoveSelected();

        var close = new Button { Text = "Close", Location = new Point(368, 284), Size = new Size(100, 34) };
        close.Click += (_, _) => Close();

        Controls.AddRange([_list, remove, close]);

        _store.Changed += OnStoreChanged;
        FormClosed += (_, _) => _store.Changed -= OnStoreChanged;
        Load += (_, _) => Reload();
    }

    private void OnStoreChanged()
    {
        if (IsHandleCreated && !IsDisposed) BeginInvoke(new Action(Reload));
    }

    private void Reload()
    {
        _list.BeginUpdate();
        _list.Items.Clear();
        foreach (var device in _store.All.OrderByDescending(d => d.LastSeen ?? d.PairedAt))
        {
            var item = new ListViewItem(new string[]
            {
                device.Name,
                device.PairedAt.LocalDateTime.ToString("d MMM yyyy"),
                device.LastSeen?.LocalDateTime.ToString("d MMM, HH:mm") ?? "never",
            })
            {
                Tag = device.Id,
            };
            _list.Items.Add(item);
        }
        if (_list.Items.Count == 0)
            _list.Items.Add(new ListViewItem("No phones paired yet") { ForeColor = Color.DimGray });
        _list.EndUpdate();
    }

    private void RemoveSelected()
    {
        var selected = _list.SelectedItems.Cast<ListViewItem>().Where(i => i.Tag is string).ToList();
        if (selected.Count == 0) return;

        var names = string.Join(", ", selected.Select(i => i.Text));
        var answer = MessageBox.Show(
            $"Remove {names}?\nThey'll be disconnected and must scan a new QR code to connect again.",
            "Remove phone", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
        if (answer != DialogResult.Yes) return;

        foreach (var item in selected) _store.Remove((string)item.Tag!);
    }
}
