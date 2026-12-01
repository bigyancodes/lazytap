using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;

namespace LazyTap.Agent;

/// <summary>
/// The agent's long-term TLS certificate. Phones remember its SHA-256 fingerprint at pairing
/// time and refuse to talk to anything else ("certificate pinning").
/// </summary>
internal sealed class AgentIdentity
{
    private static readonly byte[] Entropy = "LazyTap.Agent.Identity.v1"u8.ToArray();

    public X509Certificate2 Certificate { get; }

    /// <summary>Uppercase hex SHA-256 of the certificate (DER).</summary>
    public string Fingerprint { get; }

    private AgentIdentity(X509Certificate2 certificate)
    {
        Certificate = certificate;
        Fingerprint = Convert.ToHexString(SHA256.HashData(certificate.RawData));
    }

    public static AgentIdentity LoadOrCreate()
    {
        if (File.Exists(AppPaths.IdentityFile))
        {
            try
            {
                var pfx = ProtectedData.Unprotect(
                    File.ReadAllBytes(AppPaths.IdentityFile), Entropy, DataProtectionScope.CurrentUser);
                return new AgentIdentity(Load(pfx));
            }
            catch (Exception ex) when (ex is CryptographicException or IOException)
            {
                Log.Warn($"Couldn't load the saved identity ({ex.Message}). Creating a new one; phones must pair again.");
            }
        }

        using var key = ECDsa.Create(ECCurve.NamedCurves.nistP256);
        var request = new CertificateRequest(
            $"CN=LazyTap Agent ({Environment.MachineName})", key, HashAlgorithmName.SHA256);
        request.CertificateExtensions.Add(new X509BasicConstraintsExtension(false, false, 0, false));
        request.CertificateExtensions.Add(new X509KeyUsageExtension(X509KeyUsageFlags.DigitalSignature, false));
        request.CertificateExtensions.Add(new X509EnhancedKeyUsageExtension(
            new OidCollection { new Oid("1.3.6.1.5.5.7.3.1") }, false)); // server authentication

        using var created = request.CreateSelfSigned(
            DateTimeOffset.UtcNow.AddDays(-1), DateTimeOffset.UtcNow.AddYears(10));
        var pfxBytes = created.Export(X509ContentType.Pkcs12);

        File.WriteAllBytes(AppPaths.IdentityFile,
            ProtectedData.Protect(pfxBytes, Entropy, DataProtectionScope.CurrentUser));
        Log.Ok("Created a new agent identity.");

        // Re-load from PFX so Windows' TLS stack (SChannel) can use the private key.
        return new AgentIdentity(Load(pfxBytes));
    }

    private static X509Certificate2 Load(byte[] pfx) =>
        X509CertificateLoader.LoadPkcs12(pfx, password: null, X509KeyStorageFlags.UserKeySet);
}
