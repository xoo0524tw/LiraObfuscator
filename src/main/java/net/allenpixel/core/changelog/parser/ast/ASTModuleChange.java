package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.NameValueHolder;

import java.io.IOException;

public class ASTModuleChange extends ChangeLogEntryNode implements NameValueHolder {
    public String moduleName;

    @Override
    public void applyToChangeLog(Object object) throws FacetException, IOException {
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
