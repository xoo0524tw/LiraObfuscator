package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.TypeNameSetter;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTMethodReturnType extends ChangeLogSimpleNode implements TypeNameSetter {
    public String returnType;

    public ASTMethodReturnType() {
        super(29);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();
        ChangeLogSimpleNode.getOpaqueStrings();
        int bc = 0;

        while (bc < bb) {
            if (ba > 0) {
                this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
                bc++;
            }
        }

        ((ChangeLogASTMethodNameChange) changeLogNode).setReturnType(this.returnType);
    }

    @Override
    public void setTypeName(Object object) {
        this.returnType = (String) object;
    }
}
