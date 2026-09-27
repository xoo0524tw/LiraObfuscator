package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;
import java.util.Vector;

public class ChangeLogASTNameList extends ChangeLogSimpleNode implements ChangeLogNameHolder {
    public Vector nameParts = new Vector();

    public String buildDottedName() {
        StringBuffer stringBuffer = new StringBuffer();
        int ba = this.nameParts.size();

        for (int i = 0; i < ba; i++) {
            stringBuffer.append((String) this.nameParts.elementAt(i));
            if (i < ba - 1) {
                stringBuffer.append(".");
            }
        }

        return stringBuffer.toString();
    }

    public ChangeLogASTNameList() {
        super(22);
    }

    @Override
    public void setParsedName(Object object) {
        this.nameParts.addElement(object);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            ChangeLogNode changeLogNode1 = this;
            if (ba > 0) {
                changeLogNode1 = this.jjtGetChild(i);
            }

            changeLogNode1.interpret(this, 30872, 34067, 41973, abstractChangeLog);
        }

        ChangeLogNameHolder changeLogNameHolder = (ChangeLogNameHolder) changeLogNode;
        changeLogNameHolder.setParsedName(this.buildDottedName());
    }
}
