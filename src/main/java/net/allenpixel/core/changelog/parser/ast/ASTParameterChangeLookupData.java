package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTParameterChangeLookupData extends ChangeLogSimpleNode implements ChangeLogNameHolder {
    public String parameterChangeLookupData;

    @Override
    public void setParsedName(Object object) {
        this.parameterChangeLookupData = (String) object;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        ChangeLogSimpleNode.getOpaqueStrings();
        int bb = this.jjtGetNumChildren();
        int bc = 0;

        while (bc < bb) {
            if (ba > 0) {
                this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
                bc++;
            }
        }

        ((ChangeLogASTMethodNameChange) changeLogNode).setParameterChangeLookupData(this.parameterChangeLookupData);
    }

    public ASTParameterChangeLookupData() {
        super(20);
    }
}
