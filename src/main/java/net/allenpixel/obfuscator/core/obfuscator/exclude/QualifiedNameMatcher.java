package net.allenpixel.obfuscator.core.obfuscator.exclude;

public interface QualifiedNameMatcher extends DescribableSpec {
    boolean matchesName(String string);
}
