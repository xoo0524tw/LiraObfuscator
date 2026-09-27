package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

public abstract class FacetScriptParameterNode extends FacetScriptSimpleNode {
    public abstract String getParameterName();

    public abstract int getValueCount();

    public FacetScriptParameterNode(int ba) {
        super(ba);
    }

    public abstract String getValue(int ba);
}
