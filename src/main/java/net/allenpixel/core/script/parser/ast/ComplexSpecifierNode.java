package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.DescribableSpec;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public abstract class ComplexSpecifierNode extends FacetScriptSimpleNode {
    public abstract boolean isLiteralName();

    public ComplexSpecifierNode(int ba) {
        super(ba);
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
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
