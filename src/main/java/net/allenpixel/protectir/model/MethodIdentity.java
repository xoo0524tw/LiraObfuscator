package net.allenpixel.protectir.model;

import java.util.Objects;

/** Exact method identity bound to an input bytecode SHA-256 digest. */
public final class MethodIdentity {
    public final String owner;
    public final String name;
    public final String descriptor;
    public final int accessFlags;
    public final String bodySha256;

    public MethodIdentity(String owner, String name, String descriptor, int accessFlags, String bodySha256) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.name = Objects.requireNonNull(name, "name");
        this.descriptor = Objects.requireNonNull(descriptor, "descriptor");
        this.accessFlags = accessFlags;
        this.bodySha256 = Objects.requireNonNull(bodySha256, "bodySha256");
    }

    public String key() {
        return owner + "#" + name + "#" + descriptor;
    }

    public boolean isStatic() {
        return (accessFlags & 0x0008) != 0;
    }

    public boolean isSynchronized() {
        return (accessFlags & 0x0020) != 0;
    }

    @Override
    public String toString() {
        return key();
    }
}
