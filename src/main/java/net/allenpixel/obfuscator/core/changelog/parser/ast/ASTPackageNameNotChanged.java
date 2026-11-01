package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTPackageNameNotChanged extends ChangeLogSimpleNode {
    public ASTPackageNameNotChanged() {
        super(6);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        ((ASTPackageChange) changeLogNode).setPackageNameNotChanged();
    }
}
