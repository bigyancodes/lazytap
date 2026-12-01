namespace LazyTap.Agent;

/// <summary>Where the agent keeps its files: %LOCALAPPDATA%\LazyTap</summary>
internal static class AppPaths
{
    public static string DataDirectory { get; } = CreateDataDirectory();

    /// <summary>The agent's TLS certificate + private key, encrypted with DPAPI.</summary>
    public static string IdentityFile => Path.Combine(DataDirectory, "identity.bin");

    /// <summary>Paired phones (names + hashes of their keys, never the keys themselves).</summary>
    public static string DevicesFile => Path.Combine(DataDirectory, "devices.json");

    public static string LogFile => Path.Combine(DataDirectory, "agent.log");

    private static string CreateDataDirectory()
    {
        var path = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LazyTap");
        Directory.CreateDirectory(path);
        return path;
    }
}
