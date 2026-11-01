package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public abstract class SingleValueParameterNode extends LiraScriptParameterNode {
    public ScriptValueNode valueNode;
    public String parameterName;

    public void setParameterName(String string) {
        this.parameterName = string;
    }

    public SingleValueParameterNode(int ba) {
        super(ba);
    }

    @Override
    public int getValueCount() {
        return this.valueNode != null ? 1 : 0;
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        this.valueNode = (ScriptValueNode) this.jjtGetChild(0);
    }

    @Override
    public String getValue(int ba) {
        if (ba == 0) {
            return this.valueNode.getValue();
        } else {
            throw new IllegalArgumentException(String.valueOf(ba));
        }
    }

    @Override
    public String getParameterName() {
        return this.parameterName;
    }
}
