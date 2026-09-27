package net.allenpixel.core.script.parser;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.ast.SummarizingStatementNode;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;

public abstract class FacetScriptSimpleNode implements FacetScriptNode {
    private static int flowControlKey;
    public FacetScriptNode parent;
    public FacetScriptNode[] children;
    public int nodeTypeId;
    private static final String NO_INTERPRET_MESSAGE;

    public FacetScriptSimpleNode(int nodeTypeId) {
        this.nodeTypeId = nodeTypeId;
    }

    @Override
    public void jjtAddChild(FacetScriptNode facetScriptNode, int ba) {
        if (this.children == null) {
            this.children = new FacetScriptNode[ba + 1];
        } else if (ba >= this.children.length) {
            FacetScriptNode[] facetScriptNodes = new FacetScriptNode[ba + 1];
            System.arraycopy(this.children, 0, facetScriptNodes, 0, this.children.length);
            this.children = facetScriptNodes;
        }

        this.children[ba] = facetScriptNode;
    }

    @Override
    public void jjtSetParent(FacetScriptNode facetScriptNode) {
        this.parent = facetScriptNode;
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
        FacetScriptSimpleNode facetScriptSimpleNode1 = this;
        if (flowControlKey != 0) {
            if (this.children == null) {
                return 0;
            }

            facetScriptSimpleNode1 = this;
        }

        return facetScriptSimpleNode1.children.length;
    }

    public static String getTimestampPrefix() {
        return "[" + FacetUtils.getTimestamp() + "]";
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
    public FacetScriptNode jjtGetParent() {
        return this.parent;
    }

    public String getNodeTypeName() {
        return FacetScriptTreeConstants.NODE_NAMES[this.nodeTypeId];
    }

    public static int getFlowControlKey() {
        return flowControlKey;
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        throw new Error(NO_INTERPRET_MESSAGE + this.getNodeTypeName());
    }

    @Override
    public FacetScriptNode jjtGetChild(int ba) {
        return this.children[ba];
    }

    static {
        if (getFlowControlKey() == 0) {
            setFlowControlKey(110);
        }

        NO_INTERPRET_MESSAGE = "Node class needed or interpret() not defined for ";
    }
}
