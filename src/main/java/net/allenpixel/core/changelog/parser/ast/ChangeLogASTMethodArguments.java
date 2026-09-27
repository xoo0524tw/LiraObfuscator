package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.TypeNameSetter;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ChangeLogASTMethodArguments extends ChangeLogSimpleNode implements TypeNameSetter {
    public List argumentTypes = new ArrayList();
    private static final String ARGUMENT_SEPARATOR = ", ";

    public String buildArgumentList() {
        StringBuilder stringBuilder = new StringBuilder();
        if (this.argumentTypes != null) {
            int ba = this.argumentTypes.size();

            for (int i = 0; i < ba; i++) {
                String string = (String) this.argumentTypes.get(i);
                stringBuilder.append(string);
                if (i < this.argumentTypes.size() - 1) {
                    stringBuilder.append(ARGUMENT_SEPARATOR);
                }
            }
        }

        return stringBuilder.toString();
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int be, int ba, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            ChangeLogNode changeLogNode1 = this;
            if (ba > 0) {
                changeLogNode1 = this.jjtGetChild(i);
            }

            changeLogNode1.interpret(this, 30872, 34067, 41973, abstractChangeLog);
        }

        ChangeLogMethodSignatureNode changeLogMethodSignatureNode = (ChangeLogMethodSignatureNode) changeLogNode;
        changeLogMethodSignatureNode.setTypeName(this.buildArgumentList());
    }

    public ChangeLogASTMethodArguments() {
        super(30);
    }

    @Override
    public void setTypeName(Object object) {
        this.argumentTypes.add(object);
    }
}
