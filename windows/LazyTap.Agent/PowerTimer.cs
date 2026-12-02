namespace LazyTap.Agent;

/// <summary>
/// "Sleep / shut down / lock in N minutes", set from the phone. One timer at a time; setting a new one
/// replaces the old one. Shown on every connected phone via the state JSON ("timer").
/// </summary>
internal sealed class PowerTimer : IDisposable
{
    private const int MaxMinutes = 24 * 60;

    private readonly object _gate = new();
    private System.Threading.Timer? _timer;
    private string? _action;
    private DateTimeOffset _endsAt;

    /// <summary>Raised when a timer is set, cancelled or fires.</summary>
    public event Action? Changed;

    /// <summary>The pending action (SLEEP / SHUTDOWN / LOCK) and when it fires, or null.</summary>
    public (string Action, DateTimeOffset EndsAt)? Current
    {
        get
        {
            lock (_gate) return _action is null ? null : (_action, _endsAt);
        }
    }

    public void Start(string action, int minutes)
    {
        action = action.Trim().ToUpperInvariant();
        if (action is not ("SLEEP" or "SHUTDOWN" or "LOCK"))
        {
            Log.Warn($"Timer: unknown action {action}");
            return;
        }
        minutes = Math.Clamp(minutes, 1, MaxMinutes);

        lock (_gate)
        {
            _timer?.Dispose();
            _action = action;
            _endsAt = DateTimeOffset.UtcNow.AddMinutes(minutes);
            _timer = new System.Threading.Timer(_ => Fire(), null, TimeSpan.FromMinutes(minutes), Timeout.InfiniteTimeSpan);
        }
        Log.Info($"Timer: {action} in {minutes} min");
        Changed?.Invoke();
    }

    public void Cancel()
    {
        lock (_gate)
        {
            if (_action is null) return;
            _timer?.Dispose();
            _timer = null;
            _action = null;
        }
        Log.Info("Timer: cancelled");
        Changed?.Invoke();
    }

    private void Fire()
    {
        string? action;
        lock (_gate)
        {
            action = _action;
            _action = null;
            _timer?.Dispose();
            _timer = null;
        }
        if (action is null) return;

        Log.Info($"Timer: time's up, {action}");
        Changed?.Invoke();
        // Shut down still gives the usual 30-second warning, so it can be cancelled from the phone.
        PowerService.Run(action);
    }

    public void Dispose()
    {
        lock (_gate)
        {
            _timer?.Dispose();
            _timer = null;
            _action = null;
        }
    }
}
