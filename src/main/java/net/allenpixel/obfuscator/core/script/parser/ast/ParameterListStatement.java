package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.util.ArrayEnumeration;

import java.util.Enumeration;

public abstract class ParameterListStatement extends ParameterListStatementBase {
    public ParameterListStatement(int ba) {
        super(ba);
    }

    public final Enumeration getRenameFilterParameters() {
        int ba = super.parameters.size();
        ASTRenameFilterParameter[] aSTRenameFilterParameters = new ASTRenameFilterParameter[ba];

        for (int i = 0; i < ba; i++) {
            aSTRenameFilterParameters[i] = (ASTRenameFilterParameter) super.parameters.get(i);
        }

        return new ArrayEnumeration(aSTRenameFilterParameters);
    }
}
