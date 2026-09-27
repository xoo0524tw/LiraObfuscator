package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.core.util.FacetStringUtils;

public class WildcardNameNode extends ScriptValueNode implements QualifiedNameMatcher {
    @Override
    public final boolean matchesName(String string) {
        return FacetStringUtils.matchesWildcard(string, this.value);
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
