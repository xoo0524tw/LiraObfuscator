package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public abstract class ScriptValueNode extends LiraScriptSimpleNode {
    public String value;

    public final void setValue(String string) {
        this.value = string;
    }

    public ScriptValueNode(int ba) {
        super(ba);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
    }

    public final String getValue() {
        return this.value;
    }
}
