package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ChangeLogASTMethodSignature extends ChangeLogMethodSignatureNode {
    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bd, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();
        int bc = 0;

        while (bc < bb) {
            this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
            if (ba >= 0) {
                bc++;
            }
        }

        ((ChangeLogASTMethodNameChange) changeLogNode).setOldSignature(super.methodName, super.argumentTypes);
    }

    public ChangeLogASTMethodSignature() {
        super(26);
    }
}
