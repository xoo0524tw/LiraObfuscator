package net.allenpixel.core.script;

import net.allenpixel.core.script.parser.FacetScriptNode;

import java.util.ArrayList;
import java.util.List;

public class FacetScriptTreeState {
    public boolean nodeCreated;
    public List nodes = new ArrayList();
    public List marks = new ArrayList();
    public int stackSize = 0;
    public int currentMark = 0;

    public void closeNodeScope(FacetScriptNode facetScriptNode) {
        int ba = this.nodeArity();
        this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);

        while (true) {
            int bb = ba;
            ba += -1;
            if (bb <= 0) {
                facetScriptNode.jjtOpen();
                this.pushNode(facetScriptNode);
                this.nodeCreated = true;
                return;
            }

            FacetScriptNode facetScriptNode1 = this.popNode();
            facetScriptNode1.jjtSetParent(facetScriptNode);
            facetScriptNode.jjtAddChild(facetScriptNode1, ba);
        }
    }

    public int nodeArity() {
        return this.stackSize - this.currentMark;
    }

    public void pushNode(Object object) {
        this.nodes.add(object);
        this.stackSize++;
    }

    public FacetScriptNode popNode() {
        List list1;
        if (--this.stackSize < this.currentMark) {
            this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);
            list1 = this.nodes;
        } else {
            list1 = this.nodes;
        }

        return (FacetScriptNode) list1.remove(this.nodes.size() - 1);
    }

    public void clearNodeScope() {
        for (int i = this.stackSize; i > this.currentMark; i = this.stackSize) {
            this.popNode();
        }

        this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);
    }

    public void openNodeScope(FacetScriptNode facetScriptNode) {
        this.marks.add(this.currentMark);
        this.currentMark = this.stackSize;
        facetScriptNode.jjtClose();
    }
}
