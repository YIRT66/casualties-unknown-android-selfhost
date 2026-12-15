using System.Formats.Asn1;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;

sealed record ProofRequest(string Challenge, string[] Chain);

sealed class AndroidProof(IConfiguration config, ILogger<AndroidProof> log)
{
    private const string AttestationOid = "1.3.6.1.4.1.11129.2.1.17";
    private readonly string appId = config["CU_ANDROID_PACKAGE"] ?? "com.Orsoniks.CasualtiesUnknown";
    private readonly HashSet<string> signers = (config["CU_ANDROID_SIGNERS"] ??
        "CCFA964C38CF535D110C70895B14C4EF1C59210AE2324367037FEFDD3CAD2C7A")
        .Split(',', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries)
        .Select(value => value.Replace(":", "")).ToHashSet(StringComparer.OrdinalIgnoreCase);
    private readonly object sync = new();
    private readonly Dictionary<string, Grant> challenges = new();
    private readonly Dictionary<string, Grant> tickets = new();

    internal string? IssueChallenge(GameAccount user) => Issue(challenges, user, TimeSpan.FromMinutes(2));

    internal string? VerifyAccount(GameAccount user, string challenge)
    {
        return Consume(challenges, challenge, user.TokenDigest) is null ? null : IssueTicket(user);
    }


    internal string? Verify(GameAccount user, ProofRequest request, AndroidTrustSnapshot trust)
    {
        if (request.Chain is not { Length: >= 2 and <= 8 } ||
            request.Chain.Any(value => value is null or { Length: > 8192 }) ||
            Consume(challenges, request.Challenge, user.TokenDigest) is null)
            return null;

        var certificates = new List<X509Certificate2>();
        try
        {
            foreach (var encoded in request.Chain.Where(value => value.Length > 0))
            {
                var der = Convert.FromBase64String(encoded);
                if (X509Certificate2.GetCertContentType(der) != X509ContentType.Cert) return null;
                certificates.Add(new X509Certificate2(der));
            }
            if (certificates.Count < 2 || !VerifyChain(certificates, trust))
            {
                log.LogInformation("设备认证未通过。证书未通过 Google 信任链或撤销检查。");
                return null;
            }
            var extension = certificates[0].Extensions[AttestationOid];
            if (extension is null || !VerifyAndroidExtension(extension.RawData, Convert.FromBase64String(request.Challenge)))
            {
                log.LogInformation("设备认证未通过。硬件认证级别、挑战或 APK 签名与服务端要求不符。");
                return null;
            }
            return IssueTicket(user);
        }
        catch (Exception error) when (error is CryptographicException or FormatException or AsnContentException or OverflowException)
        {
            return null;
        }
        finally
        {
            foreach (var cert in certificates) cert.Dispose();
        }
    }

    internal GameAccount? Redeem(string ticket, string token) => Consume(tickets, ticket, AccountApi.Digest(token));

    internal string? IssueTicket(GameAccount user) => Issue(tickets, user, TimeSpan.FromSeconds(user.WebsiteId is null ? 45 : 10));

    private string? Issue(Dictionary<string, Grant> grants, GameAccount user, TimeSpan duration)
    {
        lock (sync)
        {
            var now = DateTimeOffset.UtcNow;
            foreach (var expired in grants.Where(pair => pair.Value.Expires <= now).Select(pair => pair.Key).ToArray())
                grants.Remove(expired);
            if (grants.Count >= 2048 || grants.Values.Count(grant => grant.User.Id == user.Id) >= 8) return null;
            var key = Convert.ToBase64String(RandomNumberGenerator.GetBytes(32));
            grants.Add(key, new(user, now + duration));
            return key;
        }
    }

    private GameAccount? Consume(Dictionary<string, Grant> grants, string? key, string tokenDigest)
    {
        if (key is not { Length: 44 }) return null;
        lock (sync)
        {
            if (!grants.TryGetValue(key, out var grant) || grant.Expires <= DateTimeOffset.UtcNow ||
                !CryptographicOperations.FixedTimeEquals(Convert.FromHexString(grant.User.TokenDigest), Convert.FromHexString(tokenDigest)))
                return null;
            grants.Remove(key);
            return grant.User;
        }
    }

    private static bool VerifyChain(List<X509Certificate2> certificates, AndroidTrustSnapshot trust)
    {
        using var chain = new X509Chain();
        var roots = new X509Certificate2Collection();
        try
        {
            foreach (var pem in trust.Roots) roots.Add(X509Certificate2.CreateFromPem(pem));
            var policy = chain.ChainPolicy;
            policy.TrustMode = X509ChainTrustMode.CustomRootTrust;
            policy.RevocationMode = X509RevocationMode.NoCheck;
            policy.DisableCertificateDownloads = true;
            policy.CustomTrustStore.AddRange(roots);
            policy.ExtraStore.AddRange(certificates.Skip(1).ToArray());
            return chain.Build(certificates[0]) && !chain.ChainElements.Cast<X509ChainElement>()
                .Any(element => trust.Blocked.Contains(element.Certificate.SerialNumber.TrimStart('0')));
        }
        finally { foreach (var root in roots) root.Dispose(); }
    }

    private bool VerifyAndroidExtension(byte[] raw, byte[] challenge)
    {
        var reader = new AsnReader(raw, AsnEncodingRules.DER);
        var description = reader.ReadSequence();
        description.ReadInteger();
        var attestationSecurity = description.ReadEnumeratedValue<SecurityLevel>();
        description.ReadInteger();
        var keystoreSecurity = description.ReadEnumeratedValue<SecurityLevel>();
        if (attestationSecurity is not (SecurityLevel.TrustedEnvironment or SecurityLevel.StrongBox) ||
            keystoreSecurity is not (SecurityLevel.TrustedEnvironment or SecurityLevel.StrongBox) ||
            !CryptographicOperations.FixedTimeEquals(description.ReadOctetString(), challenge)) return false;

        description.ReadOctetString();
        var software = description.ReadSequence();
        var hardware = description.ReadSequence();
        var appIdentity = ReadTagged(software, 709) ?? ReadTagged(hardware, 709);
        if (appIdentity is null) return false;
        var details = new AsnReader(appIdentity.ReadOctetString(), AsnEncodingRules.DER).ReadSequence();
        var packages = details.ReadSetOf();
        var hashes = details.ReadSetOf();
        if (!packages.HasData) return false;
        while (packages.HasData)
        {
            var package = packages.ReadSequence();
            if (System.Text.Encoding.UTF8.GetString(package.ReadOctetString()) != appId) return false;
            package.ReadInteger();
            package.ThrowIfNotEmpty();
        }

        if (!hashes.HasData) return false;
        while (hashes.HasData)
            if (!signers.Contains(Convert.ToHexString(hashes.ReadOctetString()))) return false;
        return true;
    }

    private static AsnReader? ReadTagged(AsnReader sequence, int tagNumber)
    {
        var expected = new Asn1Tag(TagClass.ContextSpecific, tagNumber, true);
        while (sequence.HasData)
        {
            if (sequence.PeekTag().HasSameClassAndValue(expected)) return sequence.ReadSequence(expected);
            sequence.ReadEncodedValue();
        }
        return null;
    }

    private enum SecurityLevel { Software, TrustedEnvironment, StrongBox }
    private sealed record Grant(GameAccount User, DateTimeOffset Expires);
}
