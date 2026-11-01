package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

public abstract class LiraScriptParameterNode extends LiraScriptSimpleNode {
    public abstract String getParameterName();

    public abstract int getValueCount();

    public LiraScriptParameterNode(int ba) {
        super(ba);
    }

    public abstract String getValue(int ba);
}
