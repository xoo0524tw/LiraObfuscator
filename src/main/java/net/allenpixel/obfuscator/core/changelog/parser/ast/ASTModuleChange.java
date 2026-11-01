package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.NameValueHolder;

import java.io.IOException;

public class ASTModuleChange extends ChangeLogEntryNode implements NameValueHolder {
    public String moduleName;

    @Override
    public void applyToChangeLog(Object object) throws LiraException, IOException {
    }

    @Override
    public void setNameValue(String string) {
        this.moduleName = string;
    }

    @Override
    public void beginEntry(Object object, Object object1) {
    }

    public ASTModuleChange() {
        super(4);
    }
}
