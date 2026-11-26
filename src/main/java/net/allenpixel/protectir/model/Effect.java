package net.allenpixel.protectir.model;

/** Observable execution effects tracked per IR instruction. */
public enum Effect {
    HEAP_READ,
    HEAP_WRITE,
    VOLATILE,
    MONITOR,
    CLASS_INIT,
    JAVA_CALLBACK,
    ALLOCATION,
    MAY_THROW
}
