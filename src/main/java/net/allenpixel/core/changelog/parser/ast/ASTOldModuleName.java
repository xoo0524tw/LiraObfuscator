package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.script.NameValueHolder;

public class ASTOldModuleName extends ChangeLogNameNode {
    @Override
    public void passNameToParent(Object object) {
        ((NameValueHolder) object).setNameValue(super.name);
    }

    public ASTOldModuleName() {
        super(8);
    }
}
