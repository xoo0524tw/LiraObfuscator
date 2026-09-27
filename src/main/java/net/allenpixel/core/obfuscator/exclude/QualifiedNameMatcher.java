package net.allenpixel.core.obfuscator.exclude;

public interface QualifiedNameMatcher extends DescribableSpec {
    boolean matchesName(String string);
}
