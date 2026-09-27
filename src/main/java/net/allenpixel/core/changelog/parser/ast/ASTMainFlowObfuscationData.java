package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTMainFlowObfuscationData extends FlowObfuscationDataNode {
    @Override
    public void applyToChangeLog(Object object) throws FacetException, IOException {
        if (super.className != null) {
            super.changeLog.addMainFlowObfuscationData(super.className, super.values);
        }
    }

    public ASTMainFlowObfuscationData() {
        super(41);
    }
}
