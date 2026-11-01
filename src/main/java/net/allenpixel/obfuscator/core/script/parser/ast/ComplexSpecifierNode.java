package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.DescribableSpec;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public abstract class ComplexSpecifierNode extends LiraScriptSimpleNode {
    public abstract boolean isLiteralName();

    public ComplexSpecifierNode(int ba) {
        super(ba);
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
    }

    public final String getChildDescription() {
        return ((DescribableSpec) this.jjtGetChild(0)).getSpecText();
    }

    public String getSpecText() {
        return ((DescribableSpec) this.jjtGetChild(0)).getSpecText();
    }
}
