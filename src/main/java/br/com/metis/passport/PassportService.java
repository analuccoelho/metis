package br.com.metis.passport;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.Base64;
import java.util.HexFormat;

/** Demo-only issuer. Signs the demo ledger snapshot. */
public final class PassportService {
    private final KeyPair keys;
    private static final byte[] DOMAIN = "METIS-PASSPORT-v1\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] LEGACY_DOMAIN = "LASTRO-DEMO-v1\n".getBytes(StandardCharsets.UTF_8);
    private PassportService(KeyPair keys) { this.keys = keys; }
    public static PassportService open(Path dir) throws Exception {
        Files.createDirectories(dir);
        Path priv = dir.resolve("issuer-private.pk8"), pub = dir.resolve("issuer-public.der");
        if (Files.exists(priv) || Files.exists(pub)) {
            if (!Files.exists(priv) || !Files.exists(pub)) throw new IllegalStateException("Par de chaves incompleto");
            var f = KeyFactory.getInstance("Ed25519");
            return new PassportService(new KeyPair(f.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(pub))), f.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(priv)))));
        }
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.write(priv, pair.getPrivate().getEncoded(), StandardOpenOption.CREATE_NEW);
        Files.write(pub, pair.getPublic().getEncoded(), StandardOpenOption.CREATE_NEW);
        return new PassportService(pair);
    }
    public String id() throws GeneralSecurityException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(keys.getPublic().getEncoded()));
    }
    String sign(byte[] payload) throws GeneralSecurityException {
        var s = Signature.getInstance("Ed25519"); s.initSign(keys.getPrivate()); s.update(DOMAIN); s.update(payload);
        return Base64.getEncoder().encodeToString(s.sign());
    }
    public boolean verify(byte[] payload, String signature) throws GeneralSecurityException {
        return verify(payload, signature, DOMAIN);
    }

    public boolean verifyLegacy(byte[] payload, String signature) throws GeneralSecurityException {
        return verify(payload, signature, LEGACY_DOMAIN);
    }

    private boolean verify(byte[] payload, String signature, byte[] domain) throws GeneralSecurityException {
        try {
            var verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(keys.getPublic());
            verifier.update(domain);
            verifier.update(payload);
            return verifier.verify(Base64.getDecoder().decode(signature));
        } catch (IllegalArgumentException | SignatureException failure) {
            return false;
        }
    }
}
