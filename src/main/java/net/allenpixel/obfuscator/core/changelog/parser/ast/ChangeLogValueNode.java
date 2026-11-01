package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public abstract class ChangeLogValueNode extends ChangeLogSimpleNode {
    public String value;

    public void setValue(String string) {
        this.value = string;
    }

    @Override
    public void interpret(ChangeLogNode changeLogNode, int ba, int bb, int bc, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
    }

    public ChangeLogValueNode(int ba) {
        super(ba);
    }

    public String getValue() {
        return this.value;
    }
}
