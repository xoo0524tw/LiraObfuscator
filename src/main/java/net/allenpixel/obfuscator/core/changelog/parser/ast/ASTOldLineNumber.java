package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTOldLineNumber extends ChangeLogSimpleNode {
    public ASTOldLineNumber() {
        super(36);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        ((ASTLineNumberChange) changeLogNode).setNewLineNumber(((ChangeLogValueNode) this.jjtGetChild(0)).getValue());
    }
}
