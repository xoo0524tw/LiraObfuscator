package net.allenpixel.obfuscator.core.classfile.insn;

public interface IntCounter {
    int getValue();

    int addAndGet(int ba);

    int incrementAndGet();

    int getAndIncrement();
}
