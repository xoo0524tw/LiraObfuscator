package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ChangeLogASTInput extends ChangeLogSimpleNode {
    public ChangeLogASTInput() {
        super(0);
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int bd, int ba, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
        int bb = this.jjtGetNumChildren();
        int bc = 0;

        while (true) {
            if (bc < bb) {
                this.jjtGetChild(bc).interpret(this, 30872, 34067, 41973, abstractChangeLog);
            } else if (ba >= 0) {
                return;
            }

            bc++;
        }
    }
}
