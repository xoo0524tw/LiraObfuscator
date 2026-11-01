package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.TypeNameSetter;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;
import java.util.Vector;

public class ChangeLogASTQualifiedType extends ChangeLogSimpleNode {
    public int arrayDimensions;
    public Vector nameParts = new Vector();
    private static final String ARRAY_SUFFIX = "[]";

    public ChangeLogASTQualifiedType() {
        super(31);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            ChangeLogNode changeLogNode1 = this;
            if (ba >= 0) {
                changeLogNode1 = this.jjtGetChild(i);
            }

            changeLogNode1.interpret(this, 30872, 34067, 41973, abstractChangeLog);
        }

        TypeNameSetter typeNameSetter = (TypeNameSetter) changeLogNode;
        typeNameSetter.setTypeName(this.buildTypeName());
    }

    public String buildTypeName() {
        StringBuilder stringBuilder = new StringBuilder();
        int ba = this.nameParts.size();
        if (ba != 0) {
            for (int i = 0; i < ba; i++) {
                String string = (String) this.nameParts.elementAt(i);
                stringBuilder.append(string);
                if (i < this.nameParts.size() - 1) {
                    stringBuilder.append(".");
                }
            }
        }

        for (int i = 0; i < this.arrayDimensions; i++) {
            stringBuilder.append(ARRAY_SUFFIX);
        }

        return stringBuilder.toString();
    }

    public void addNamePart(String string) {
        this.nameParts.addElement(string);
    }

    public void incrementArrayDimensions() {
        this.arrayDimensions++;
    }
}
