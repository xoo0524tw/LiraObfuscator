package net.allenpixel.obfuscator.core.script.parser;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.ast.SummarizingStatementNode;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;

public abstract class LiraScriptSimpleNode implements LiraScriptNode {
    private static int flowControlKey;
    public LiraScriptNode parent;
    public LiraScriptNode[] children;
    public int nodeTypeId;
    private static final String NO_INTERPRET_MESSAGE;

    public LiraScriptSimpleNode(int nodeTypeId) {
        this.nodeTypeId = nodeTypeId;
    }

    @Override
    public void jjtAddChild(LiraScriptNode liraScriptNode, int ba) {
        if (this.children == null) {
            this.children = new LiraScriptNode[ba + 1];
        } else if (ba >= this.children.length) {
            LiraScriptNode[] liraScriptNodes = new LiraScriptNode[ba + 1];
            System.arraycopy(this.children, 0, liraScriptNodes, 0, this.children.length);
            this.children = liraScriptNodes;
        }

        this.children[ba] = liraScriptNode;
    }

    @Override
    public void jjtSetParent(LiraScriptNode liraScriptNode) {
        this.parent = liraScriptNode;
    }

    @Override
    public void jjtOpen() {
    }

    public static int getFlowPredicate() {
        return getFlowControlKey() == 0 ? 52 : 0;
    }

    @Override
    public int jjtGetNumChildren() {
        int flowControlKey = getFlowControlKey();
        LiraScriptSimpleNode liraScriptSimpleNode1 = this;
        if (flowControlKey != 0) {
            if (this.children == null) {
                return 0;
            }

            liraScriptSimpleNode1 = this;
        }

        return liraScriptSimpleNode1.children.length;
    }

    public static String getTimestampPrefix() {
        return "[" + LiraUtils.getTimestamp() + "]";
    }

    @Override
    public void jjtClose() {
    }

    public static void setFlowControlKey(int ba) {
        flowControlKey = 110;
    }

    @Override
    public SummarizingStatementNode getSummarizingStatement() {
        return this.parent.getSummarizingStatement();
    }

    @Override
    public LiraScriptNode jjtGetParent() {
        return this.parent;
    }

    public String getNodeTypeName() {
        return LiraScriptTreeConstants.NODE_NAMES[this.nodeTypeId];
    }

    public static int getFlowControlKey() {
        return flowControlKey;
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        throw new Error(NO_INTERPRET_MESSAGE + this.getNodeTypeName());
    }

    @Override
    public LiraScriptNode jjtGetChild(int ba) {
        return this.children[ba];
    }

    static {
        if (getFlowControlKey() == 0) {
            setFlowControlKey(110);
        }

        NO_INTERPRET_MESSAGE = "Node class needed or interpret() not defined for ";
    }
}
