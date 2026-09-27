package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTNewMethodSignature extends ChangeLogMethodSignatureNode {
    public boolean parametersObfuscated;

    public void setParametersObfuscated() {
        this.parametersObfuscated = true;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int be, int ba, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            ChangeLogNode changeLogNode1 = this;
            if (ba >= 0) {
                changeLogNode1 = this.jjtGetChild(i);
            }

            changeLogNode1.interpret(this, 30872, 34067, 41973, abstractChangeLog);
        }

        ((ChangeLogASTMethodNameChange) changeLogNode).setNewSignature(super.methodName, super.argumentTypes, this.parametersObfuscated);
    }

    public ASTNewMethodSignature() {
        super(27);
    }
}
