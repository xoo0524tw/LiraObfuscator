package net.allenpixel.obfuscator.nativetool.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/** Build seed generation and key derivation for per-build encryption diversification. */
public final class BuildSeed {
    private BuildSeed() {}

    /** Resource path where the 32-byte seed is stored. */
    public static final String SEED_RESOURCE = "META-INF/lira/seed.bin";

    /** Generate a fresh 32-byte cryptographic seed. */
    public static byte[] generate() {
        byte[] seed = new byte[32];
        new SecureRandom().nextBytes(seed);
        return seed;
    }

    /** Derive a 32-byte encryption key from seed + domain tag via SHA-256.
     *  Domain separation ensures different purposes derive distinct keys from the same seed. */
    public static byte[] deriveKey(byte[] seed, String domainTag) {
        if (seed.length != 32) throw new IllegalArgumentException("seed must be 32 bytes");
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            sha256.update(seed);
            sha256.update(domainTag.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return sha256.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("SHA-256 unavailable", e);
        }
    }

    /** Read the build seed from a JAR resource. */
    public static byte[] fromResource(Class<?> anchor) throws IOException {
        try (InputStream in = anchor.getClassLoader().getResourceAsStream(SEED_RESOURCE)) {
            if (in == null) throw new IOException("Missing " + SEED_RESOURCE);
            byte[] seed = in.readNBytes(32);
            if (seed.length != 32) throw new IOException("Invalid seed: expected 32 bytes, got " + seed.length);
            return seed;
        }
    }

    /** Read a seed from disk (for tooling). */
    public static byte[] fromFile(Path path) throws IOException {
        byte[] data = Files.readAllBytes(path);
        if (data.length != 32) throw new IOException("Invalid seed file: expected 32 bytes, got " + data.length);
        return data;
    }

    /** Write a seed to disk. */
    public static void toFile(byte[] seed, Path path) throws IOException {
        if (seed.length != 32) throw new IllegalArgumentException("seed must be 32 bytes");
        Files.createDirectories(path.getParent());
        Files.write(path, seed);
    }
}
