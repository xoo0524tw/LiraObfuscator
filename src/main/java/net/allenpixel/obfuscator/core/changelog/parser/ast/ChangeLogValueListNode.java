package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.changelog.AbstractChangeLog;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogNode;
import net.allenpixel.obfuscator.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public abstract class ChangeLogValueListNode extends ChangeLogSimpleNode {
    @Override
    public final void interpret(ChangeLogNode changeLogNode, int bc, int bd, int be, AbstractChangeLog abstractChangeLog) throws LiraException, IOException {
        FlowObfuscationDataNode flowObfuscationDataNode = (FlowObfuscationDataNode) changeLogNode;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            String string = ((ChangeLogValueNode) this.jjtGetChild(i)).getValue();
            flowObfuscationDataNode.addValue(string);
        }
    }

    public ChangeLogValueListNode(int ba) {
        super(ba);
    }
}
