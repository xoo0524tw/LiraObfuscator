package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.script.NameValueHolder;

public class ASTOldModuleName extends ChangeLogNameNode {
    @Override
    public void passNameToParent(Object object) {
        ((NameValueHolder) object).setNameValue(super.name);
    }

    public ASTOldModuleName() {
        super(8);
    }
}
