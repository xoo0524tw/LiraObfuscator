package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;

public class WildcardNameNode extends ScriptValueNode implements QualifiedNameMatcher {
    @Override
    public final boolean matchesName(String string) {
        return LiraStringUtils.matchesWildcard(string, this.value);
    }

    public WildcardNameNode(int ba) {
        super(ba);
    }

    @Override
    public final String getSpecText() {
        return this.value;
    }

    public boolean isExactName() {
        return this.value.indexOf("*") == -1;
    }
}
