package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ChangeLogASTName extends ChangeLogValueNode {
    public ChangeLogASTName() {
        super(33);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        long bd = ((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 42379030247544L;
        ChangeLogNameHolder changeLogNameHolder = (ChangeLogNameHolder) changeLogNode;
        String string = this.getValue();
        changeLogNameHolder.setParsedName(string);
    }
}
