package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public abstract class ChangeLogValueNode extends ChangeLogSimpleNode {
    public String value;

    public void setValue(String string) {
        this.value = string;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
    }

    public ChangeLogValueNode(int ba) {
        super(ba);
    }

    public String getValue() {
        return this.value;
    }
}
