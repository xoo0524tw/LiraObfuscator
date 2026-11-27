package net.allenpixel.obfuscator.nativetool;

import net.allenpixel.obfuscator.vmtool.VmRewriter;

public final class ModeOptionCheck {
    public static void main(String[] args) throws Exception {
        for (String mode : new String[]{"legacy", "typed-auto", "typed-required"}) {
            if (!VmRewriter.FieldMode.fromOption(mode).label().equals(mode))
                throw new AssertionError("field mode round trip: " + mode);
            if (!VmRewriter.InvokeMode.fromOption(mode).label().equals(mode))
                throw new AssertionError("invoke mode round trip: " + mode);
        }
        for (String mode : new String[]{"legacy", "direct-auto", "direct-required", "native-vm-auto", "native-vm-required"}) {
            if (!net.allenpixel.obfuscator.nativeaot.DirectNativeMode.fromOption(mode).label().equals(mode))
                throw new AssertionError("native mode round trip: " + mode);
        }
        reject("--vm-field-mode must be", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--vm-field-mode", "typed");
        reject("--vm-field-mode requires VM mode", "--in", "absent.jar", "--out", "unused.jar",
                "--select", "absent.txt", "--vm-field-mode", "typed-auto");
        reject("Duplicate argument", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--vm-field-mode", "legacy", "--vm-field-mode", "typed-auto");
        reject("--vm-invoke-mode must be", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--vm-invoke-mode", "typed");
        reject("--native-mode must be", "--in", "absent.jar", "--out", "unused.jar",
                "--select", "absent.txt", "--native-mode", "aot");
        reject("--native-mode requires --select", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--native-mode", "direct-auto");
        for (String profile : new String[]{"balanced", "speed", "size"}) {
            if (!net.allenpixel.obfuscator.nativetool.compile.NativeOptProfile.fromOption(profile).label().equals(profile))
                throw new AssertionError("opt profile round trip: " + profile);
        }
        reject("--native-opt-profile must be", "--in", "absent.jar", "--out", "unused.jar",
                "--select", "absent.txt", "--native-opt-profile", "turbo");
        reject("--native-opt-profile requires", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--native-opt-profile", "speed");
        reject("--native-envelope-seed requires", "--in", "absent.jar", "--out", "unused.jar",
                "--vm-select", "absent.txt", "--native-envelope-seed", "0x1234");
        reject("Invalid 64-bit envelope seed", "--in", "absent.jar", "--out", "unused.jar",
                "--select", "absent.txt", "--native-envelope-seed", "bad_hex");
        System.out.println("Mode option contracts passed");
    }

    private static void reject(String message, String... args) throws Exception {
        try {
            Main.main(args);
            throw new AssertionError("invalid mode options accepted");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains(message)) throw expected;
        }
    }
}
