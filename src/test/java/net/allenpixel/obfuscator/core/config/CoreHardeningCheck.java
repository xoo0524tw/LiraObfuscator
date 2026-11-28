package net.allenpixel.obfuscator.core.config;

import net.allenpixel.obfuscator.nativetool.gen.CEmitter;

import java.util.HashMap;
import java.util.Map;

/** Unit verification for core flow instruction-count windowing and capability envelope handshake. */
public final class CoreHardeningCheck {
    private static int checks;

    public static void main(String[] args) {
        Map<String, String> saved = snapshotProps(
                CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS,
                CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS,
                CoreHardeningConfig.PROP_NATIVE_ENVELOPE_SEED,
                CoreHardeningConfig.PROP_COUPLE_INDY,
                CoreHardeningConfig.PROP_COUPLE_FLOW
        );
        try {
            clearProps(saved);
            verifyDefaults();
            verifyWindowBounds();
            verifyEnvelopeSeedAndMasks();
            verifyOneWayHashAndLookup();
            verifyValidationFailures();
        } finally {
            restoreProps(saved);
        }
        System.out.println("CoreHardeningCheck passed (" + checks + " checks)");
    }

    private static void verifyDefaults() {
        CoreHardeningConfig cfg = CoreHardeningConfig.fromSystemProperties();
        assertTrue(cfg.flowMinInstructions() == 0, "default min == 0");
        assertTrue(cfg.flowMaxInstructions() == 0, "default max == 0");
        assertTrue(!cfg.hasFlowWindow(), "default hasFlowWindow == false");
        assertTrue(cfg.shouldObfuscateFlow(1), "default allows tiny method");
        assertTrue(cfg.shouldObfuscateFlow(100_000), "default allows huge method");
        assertTrue(cfg.nativeEnvelopeSeed() == null, "default seed == null");
        assertTrue(!cfg.isIndyEnvelopeCoupled(), "default indy coupling disabled");
        assertTrue(!cfg.isFlowEnvelopeCoupled(), "default flow coupling disabled");
    }

    private static void verifyWindowBounds() {
        System.setProperty(CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS, "16");
        System.setProperty(CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS, "256");
        CoreHardeningConfig bounded = CoreHardeningConfig.fromSystemProperties();
        assertTrue(bounded.hasFlowWindow(), "bounded hasFlowWindow");
        assertTrue(!bounded.shouldObfuscateFlow(0), "0 < 16 skipped");
        assertTrue(!bounded.shouldObfuscateFlow(15), "15 < 16 skipped");
        assertTrue(bounded.shouldObfuscateFlow(16), "16 included");
        assertTrue(bounded.shouldObfuscateFlow(128), "128 included");
        assertTrue(bounded.shouldObfuscateFlow(256), "256 included");
        assertTrue(!bounded.shouldObfuscateFlow(257), "257 > 256 skipped");

        System.clearProperty(CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS);
        CoreHardeningConfig minOnly = CoreHardeningConfig.fromSystemProperties();
        assertTrue(!minOnly.shouldObfuscateFlow(10), "minOnly skips 10");
        assertTrue(minOnly.shouldObfuscateFlow(16), "minOnly includes 16");
        assertTrue(minOnly.shouldObfuscateFlow(99_999), "minOnly allows unbounded upper");

        System.clearProperty(CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS);
        System.setProperty(CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS, "200");
        CoreHardeningConfig maxOnly = CoreHardeningConfig.fromSystemProperties();
        assertTrue(maxOnly.shouldObfuscateFlow(1), "maxOnly allows 1");
        assertTrue(maxOnly.shouldObfuscateFlow(200), "maxOnly includes 200");
        assertTrue(!maxOnly.shouldObfuscateFlow(201), "maxOnly skips 201");
        System.clearProperty(CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS);
    }

    private static void verifyEnvelopeSeedAndMasks() {
        long hexSeed = CoreHardeningConfig.parseSeed("0xDEADBEEFCAFEBABE");
        assertTrue(hexSeed == 0xDEADBEEFCAFEBABEL, "unsigned hex 64-bit parse");
        assertTrue(CoreHardeningConfig.parseSeed("123456789012345") == 123456789012345L, "decimal parse");
        assertTrue(CoreHardeningConfig.parseSeed("-42") == -42L, "negative decimal parse");

        int[] masks = CEmitter.deriveEnvelopeMasks(hexSeed);
        assertTrue(masks.length == 3, "three derived masks");
        long tok1 = CEmitter.expectedIntegrityToken(masks[0], masks[1], masks[2]);
        long tok2 = CEmitter.expectedIntegrityTokenForSeed(hexSeed);
        assertTrue(tok1 == tok2, "seed token matches manual mask token");
        assertTrue(tok1 != 0L, "token is non-zero");

        long otherTok = CEmitter.expectedIntegrityTokenForSeed(hexSeed ^ 1L);
        assertTrue(otherTok != tok1, "1-bit seed change produces distinct token");

        System.setProperty(CoreHardeningConfig.PROP_NATIVE_ENVELOPE_SEED, "0xDEADBEEFCAFEBABE");
        CoreHardeningConfig coupled = CoreHardeningConfig.fromSystemProperties();
        assertTrue(coupled.isIndyEnvelopeCoupled(), "indy coupled when seed set");
        assertTrue(coupled.isFlowEnvelopeCoupled(), "flow coupled when seed set");
        assertTrue(coupled.expectedNativeEnvelope() == tok1, "config token matches CEmitter");

        System.setProperty(CoreHardeningConfig.PROP_COUPLE_FLOW, "false");
        CoreHardeningConfig indyOnly = CoreHardeningConfig.fromSystemProperties();
        assertTrue(indyOnly.isIndyEnvelopeCoupled(), "indy stays enabled");
        assertTrue(!indyOnly.isFlowEnvelopeCoupled(), "flow toggleable off");

        System.setProperty(CoreHardeningConfig.PROP_COUPLE_FLOW, "true");
        System.setProperty(CoreHardeningConfig.PROP_COUPLE_INDY, "false");
        CoreHardeningConfig flowOnly = CoreHardeningConfig.fromSystemProperties();
        assertTrue(!flowOnly.isIndyEnvelopeCoupled(), "indy toggleable off");
        assertTrue(flowOnly.isFlowEnvelopeCoupled(), "flow stays enabled");

        System.clearProperty(CoreHardeningConfig.PROP_NATIVE_ENVELOPE_SEED);
        System.clearProperty(CoreHardeningConfig.PROP_COUPLE_INDY);
        System.clearProperty(CoreHardeningConfig.PROP_COUPLE_FLOW);
    }

    private static void verifyOneWayHashAndLookup() {
        long env = CEmitter.expectedIntegrityTokenForSeed(0x55B1C0DECAFE4242L);
        long salt = 0x123456789ABCDEF1L;
        long cleanHash = CoreHardeningConfig.oneWayEnvelopeHash(env, salt);
        assertTrue(cleanHash != env && cleanHash != 0L, "one-way hash differs from raw envelope");
        for (int bit = 0; bit < 64; bit++) {
            long bad = CoreHardeningConfig.oneWayEnvelopeHash(env ^ (1L << bit), salt);
            assertTrue(bad != cleanHash, "1-bit envelope flip at bit " + bit + " changes hash");
        }
        Map<String, String> envFallback = new HashMap<>();
        envFallback.put(CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS, "20");
        envFallback.put(CoreHardeningConfig.PROP_FLOW_MAX_INSTRUCTIONS, "100");
        envFallback.put(CoreHardeningConfig.PROP_NATIVE_ENVELOPE_SEED, "0x55B1C0DECAFE4242");
        envFallback.put(CoreHardeningConfig.PROP_COUPLE_FLOW, "false");
        CoreHardeningConfig fromMap = CoreHardeningConfig.fromLookup(envFallback::get);
        assertTrue(fromMap.flowMinInstructions() == 20 && fromMap.flowMaxInstructions() == 100, "lookup parses window");
        assertTrue(fromMap.isIndyEnvelopeCoupled() && !fromMap.isFlowEnvelopeCoupled(), "lookup parses envelope toggles");
        assertTrue(fromMap.expectedNativeEnvelope() == env, "lookup expected envelope matches CEmitter");
    }

    private static void verifyValidationFailures() {
        expectIllegal(() -> new CoreHardeningConfig(-1, 0, null, true, true), "negative min");
        expectIllegal(() -> new CoreHardeningConfig(0, -5, null, true, true), "negative max");
        expectIllegal(() -> new CoreHardeningConfig(300, 100, null, true, true), "min > max");
        expectIllegal(() -> CoreHardeningConfig.parseSeed("not-a-seed"), "bad seed");
        expectIllegal(() -> CoreHardeningConfig.parseSeed("   "), "blank seed");
        expectIllegal(() -> CoreHardeningConfig.parseSeed("0x+1234"), "hex leading plus");
        expectIllegal(() -> CoreHardeningConfig.parseSeed("-0xFFFFFFFFFFFFFFFF"), "negative hex overflow");
        System.setProperty(CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS, "abc");
        expectIllegal(CoreHardeningConfig::fromSystemProperties, "bad min int");
        System.clearProperty(CoreHardeningConfig.PROP_FLOW_MIN_INSTRUCTIONS);
        System.setProperty(CoreHardeningConfig.PROP_COUPLE_INDY, "maybe");
        expectIllegal(CoreHardeningConfig::fromSystemProperties, "bad bool");
        System.clearProperty(CoreHardeningConfig.PROP_COUPLE_INDY);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Failed: " + msg);
        }
        checks++;
    }

    private static void expectIllegal(Runnable r, String label) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException for: " + label);
    }

    private static Map<String, String> snapshotProps(String... keys) {
        Map<String, String> m = new HashMap<>();
        for (String k : keys) {
            m.put(k, System.getProperty(k));
        }
        return m;
    }

    private static void clearProps(Map<String, String> m) {
        for (String k : m.keySet()) {
            System.clearProperty(k);
        }
    }

    private static void restoreProps(Map<String, String> m) {
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (e.getValue() == null) {
                System.clearProperty(e.getKey());
            } else {
                System.setProperty(e.getKey(), e.getValue());
            }
        }
    }
}
