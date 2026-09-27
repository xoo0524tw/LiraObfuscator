package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.AbstractChangeLog;
import net.allenpixel.core.changelog.parser.ChangeLogNode;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public abstract class ChangeLogValueListNode extends ChangeLogSimpleNode {
    @Override
    public final void interpret(ChangeLogNode changeLogNode, int bc, int bd, int be, AbstractChangeLog abstractChangeLog) throws FacetException, IOException {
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
