package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.ChangeLogNameHolder;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ChangeLogASTName extends ChangeLogValueNode {
    public ChangeLogASTName() {
        super(33);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        long bd = ((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 42379030247544L;
        ChangeLogNameHolder changeLogNameHolder = (ChangeLogNameHolder) changeLogNode;
        String string = this.getValue();
        changeLogNameHolder.setParsedName(string);
    }
}
