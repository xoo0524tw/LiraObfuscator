package net.allenpixel.core.changelog.parser;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface ChangeLogNode {
    void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws FacetException, IOException;

    ChangeLogNode jjtGetChild(int ba);

    void jjtOpen();

    void dump();

    void jjtSetParent(ChangeLogNode changeLogNode);

    void jjtClose();

    int jjtGetNumChildren();

    void jjtAddChild(ChangeLogNode changeLogNode, int ba);
}
