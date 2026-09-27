package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ChangeLogASTNewMethodName extends ChangeLogSimpleNode implements ChangeLogNameHolder {
    public String newMethodName;

    public ChangeLogASTNewMethodName() {
        super(18);
    }

    @Override
    public void setParsedName(Object object) {
        this.newMethodName = (String) object;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        long bh = (long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48;
        long bd = ((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 125719108998908L;
        long bi = ((long) ba << 32 | (long) bb << 48 >>> 32 | (long) bc << 48 >>> 48) ^ 0L;
        int be = (int) ((bh ^ 0L) >>> 32);
        int bf = (int) (bi << 32 >>> 48);
        int bg = (int) (bi << 48 >>> 48);
        this.jjtGetChild(0).interpret(this, be, bf, bg, abstractChangeLog);
        ChangeLogASTMethodNameChange changeLogASTMethodNameChange = (ChangeLogASTMethodNameChange) changeLogNode;
        String string = this.newMethodName;
        changeLogASTMethodNameChange.setNewMethodName(string);
    }
}
