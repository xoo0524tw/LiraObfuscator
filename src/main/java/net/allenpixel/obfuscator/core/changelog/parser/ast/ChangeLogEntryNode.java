package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public abstract class ChangeLogEntryNode extends ChangeLogSimpleNode {
    public AbstractChangeLog changeLog;

    public ChangeLogEntryNode(int ba) {
        super(ba);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        this.changeLog = abstractChangeLog;
        int bb = this.jjtGetNumChildren();
        this.beginEntry(abstractChangeLog, bb);
        int bc = 0;

        while (bc < bb) {
            this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
            if (ba > 0) {
                bc++;
            }
        }

        this.applyToChangeLog(abstractChangeLog);
    }

    public abstract void applyToChangeLog(Object object) throws LiraException, IOException;

    public abstract void beginEntry(Object object, Object object1);
}
