package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public abstract class ScriptValueNode extends FacetScriptSimpleNode {
    public String value;

    public final void setValue(String string) {
        this.value = string;
    }

    public ScriptValueNode(int ba) {
        super(ba);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
    }

    public final String getValue() {
        return this.value;
    }
}
