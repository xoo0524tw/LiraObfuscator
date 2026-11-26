package net.allenpixel.protectir.model;

import java.util.Objects;

/** SSA typed value. Every definition produces a unique value ID. */
public final class Value {
    public final int id;
    public final IrType type;
    public final String refVerifierType;
    public final boolean uninitialized;
    public final int uninitializedNewId; // instruction id of NEW_OBJECT when uninitialized, else -1
    public final PolicyMetadata policy;

    public Value(int id, IrType type, String refVerifierType, boolean uninitialized,
                 int uninitializedNewId, PolicyMetadata policy) {
        if (id < 0) throw new IllegalArgumentException("Negative value id: " + id);
        this.id = id;
        this.type = Objects.requireNonNull(type, "type");
        if (type == IrType.VOID) throw new IllegalArgumentException("Value cannot have VOID type");
        this.refVerifierType = refVerifierType;
        this.uninitialized = uninitialized;
        this.uninitializedNewId = uninitializedNewId;
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public static Value primitive(int id, IrType type, PolicyMetadata policy) {
        if (type == IrType.REF || type == IrType.VOID)
            throw new IllegalArgumentException("Expected primitive type, got " + type);
        return new Value(id, type, null, false, -1, policy);
    }

    public static Value ref(int id, String verifierType, PolicyMetadata policy) {
        return new Value(id, IrType.REF, verifierType, false, -1, policy);
    }

    public static Value uninitRef(int id, String className, int newInsnId, PolicyMetadata policy) {
        return new Value(id, IrType.REF, className, true, newInsnId, policy);
    }

    @Override
    public String toString() {
        return "v" + id + ":" + type + (uninitialized ? "(uninit@" + uninitializedNewId + ")" : "");
    }
}
