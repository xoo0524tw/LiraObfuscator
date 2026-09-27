package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTParameterChangeData extends ChangeLogSimpleNode implements ChangeLogNameHolder {
    public String parameterChangeData;

    public ASTParameterChangeData() {
        super(19);
    }

    @Override
    public void setParsedName(Object object) {
        this.parameterChangeData = (String) object;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bc, int bd, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).interpret(this, 30872, 34067, 41973, abstractChangeLog);
        }

        ((ChangeLogASTMethodNameChange) changeLogNode).setParameterChangeData(this.parameterChangeData);
    }
}
