package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.TypeNameSetter;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTFieldType extends ChangeLogSimpleNode implements TypeNameSetter {
    public String typeName;

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();
        int bc = 0;

        while (bc < bb) {
            this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
            if (ba > 0) {
                bc++;
            }
        }

        ((ChangeLogASTFieldNameChange) changeLogNode).setFieldType(this.typeName);
    }

    public ASTFieldType() {
        super(28);
    }

    @Override
    public void setTypeName(Object object) {
        this.typeName = (String) object;
    }
}
