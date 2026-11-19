package net.allenpixel.obfuscator.nativetool.classfile;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/** Identifies classes whose actual entry depends on the payload JVM version. */
public final class MultiReleaseClasses {
    private static final String PREFIX = "META-INF/versions/";
    private static final Pattern VERSIONED_CLASS =
            Pattern.compile(PREFIX + "([1-9][0-9]*)/(.+)\\.class");
    private static final String REASON = "class has a versioned JAR entry";

    private final Set<String> owners = new HashSet<>();
    private final Set<String> entries = new HashSet<>();

    public MultiReleaseClasses(JarFile jar) throws IOException {
        var manifest = jar.getManifest();
        if (manifest == null
                || !Boolean.parseBoolean(manifest.getMainAttributes().getValue(Attributes.Name.MULTI_RELEASE))) {
            return;
        }
        jar.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> {
            var match = VERSIONED_CLASS.matcher(entry.getName());
            if (!match.matches()) return;
            int version;
            try {
                version = Integer.parseInt(match.group(1));
            } catch (NumberFormatException e) {
                return;
            }
            if (version < 9) return;
            owners.add(match.group(2));
            entries.add(entry.getName());
        });
    }

    public static boolean isVersionPath(String path) {
        return path.startsWith(PREFIX);
    }

    public boolean hasVersion(String owner) {
        return owners.contains(owner);
    }

    public boolean isActiveEntry(String path) {
        return entries.contains(path);
    }

    public void verifySelection(Collection<String> selected, String backend) {
        for (String identity : selected) {
            if (hasVersion(identity.split("#", 2)[0])) throw rejection(backend, identity);
        }
    }

    public static CapabilityRejected rejection(String backend, String identity) {
        return new CapabilityRejected(backend, identity, "MULTI_RELEASE_OWNER_UNSUPPORTED", REASON);
    }
}
