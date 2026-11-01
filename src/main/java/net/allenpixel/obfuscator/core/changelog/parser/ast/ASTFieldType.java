package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.TypeNameSetter;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTFieldType extends ChangeLogSimpleNode implements TypeNameSetter {
    public String typeName;

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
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
