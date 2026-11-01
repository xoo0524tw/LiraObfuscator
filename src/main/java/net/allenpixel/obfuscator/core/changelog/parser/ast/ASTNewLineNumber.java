package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTNewLineNumber extends ChangeLogSimpleNode {
    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        int bd = (int) ((((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 29099041019815L) >>> 48);
        long be = (((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 29099041019815L) << 16 >>> 16;
        ASTLineNumberChange aSTLineNumberChange = (ASTLineNumberChange) changeLogNode;
        String string1 = ((ChangeLogValueNode) this.jjtGetChild(0)).getValue();
        short bf = (short) bd;
        String string = string1;
        aSTLineNumberChange.addOldLineNumber(string);
    }

    public ASTNewLineNumber() {
        super(37);
    }
}
