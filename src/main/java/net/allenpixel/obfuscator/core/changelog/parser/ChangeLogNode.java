package net.allenpixel.obfuscator.core.changelog.parser;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface ChangeLogNode {
    void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException;

    ChangeLogNode jjtGetChild(int ba);

    void jjtOpen();

    void dump();

    void jjtSetParent(ChangeLogNode changeLogNode);

    void jjtClose();

    int jjtGetNumChildren();

    void jjtAddChild(ChangeLogNode changeLogNode, int ba);
}
