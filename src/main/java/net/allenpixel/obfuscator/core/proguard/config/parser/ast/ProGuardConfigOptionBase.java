package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public abstract class ProGuardConfigOptionBase extends ProGuardConfigSimpleNode {
    public int lineNumber;

    public int getLineNumber() {
        return this.lineNumber;
    }

    public ProGuardConfigOptionBase getPreviousOption() {
        return ((ASTProduction8) this.jjtGetParent()).getPreviousOption();
    }

    public abstract String getOptionName();

    @Override
    public abstract void translate(Object object, Object object1) throws LiraException, IOException;

    public ProGuardConfigOptionBase(int ba) {
        super(ba);
    }

    public abstract void translateOption(Object object) throws LiraException, IOException;

    public void setLineNumber(int lineNumber) {
        this.lineNumber = lineNumber;
    }
}
