package net.allenpixel.obfuscator.core.script;

import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.util.ArrayList;
import java.util.List;

public class LiraScriptTreeState {
    public boolean nodeCreated;
    public List nodes = new ArrayList();
    public List marks = new ArrayList();
    public int stackSize = 0;
    public int currentMark = 0;

    public void closeNodeScope(LiraScriptNode liraScriptNode) {
        int ba = this.nodeArity();
        this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);

        while (true) {
            int bb = ba;
            ba += -1;
            if (bb <= 0) {
                liraScriptNode.jjtOpen();
                this.pushNode(liraScriptNode);
                this.nodeCreated = true;
                return;
            }

            LiraScriptNode liraScriptNode1 = this.popNode();
            liraScriptNode1.jjtSetParent(liraScriptNode);
            liraScriptNode.jjtAddChild(liraScriptNode1, ba);
        }
    }

    public int nodeArity() {
        return this.stackSize - this.currentMark;
    }

    public void pushNode(Object object) {
        this.nodes.add(object);
        this.stackSize++;
    }

    public LiraScriptNode popNode() {
        List list1;
        if (--this.stackSize < this.currentMark) {
            this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);
            list1 = this.nodes;
        } else {
            list1 = this.nodes;
        }

        return (LiraScriptNode) list1.remove(this.nodes.size() - 1);
    }

    public void clearNodeScope() {
        for (int i = this.stackSize; i > this.currentMark; i = this.stackSize) {
            this.popNode();
        }

        this.currentMark = (Integer) this.marks.remove(this.marks.size() - 1);
    }

    public void openNodeScope(LiraScriptNode liraScriptNode) {
        this.marks.add(this.currentMark);
        this.currentMark = this.stackSize;
        liraScriptNode.jjtClose();
    }
}
