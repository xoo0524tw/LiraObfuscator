package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTOldLineNumber extends ChangeLogSimpleNode {
    public ASTOldLineNumber() {
        super(36);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        ((ASTLineNumberChange) changeLogNode).setNewLineNumber(((ChangeLogValueNode) this.jjtGetChild(0)).getValue());
    }
}
