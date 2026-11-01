package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.ClassNameNodeSetter;

public class ChangeLogASTOldClassName extends ChangeLogNameNode {
    @Override
    public void passNameToParent(Object object) {
        ((ClassNameNodeSetter) object).acceptClassName(super.name);
    }

    public ChangeLogASTOldClassName() {
        super(11);
    }
}
