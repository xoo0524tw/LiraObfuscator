package net.allenpixel.obfuscator.core.changelog.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTMainFlowObfuscationData extends FlowObfuscationDataNode {
    @Override
    public void applyToChangeLog(Object object) throws LiraException, IOException {
        if (super.className != null) {
            super.changeLog.addMainFlowObfuscationData(super.className, super.values);
        }
    }

    public ASTMainFlowObfuscationData() {
        super(41);
    }
}
