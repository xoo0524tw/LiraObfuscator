package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;

import java.io.IOException;
import java.util.List;

public abstract class ContainedInStatementBase extends ParameterListStatement {
    public ContainedInStatementBase(int ba) {
        super(ba);
    }

    @Override
    public void processParameters(int ba, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException {
        ASTContainedInClause aSTContainedInClause = null;

        for (int i = 0; i < ba; i++) {
            LiraScriptNode liraScriptNode = this.jjtGetChild(i);
            if (liraScriptNode instanceof ASTContainedInClause) {
                aSTContainedInClause = (ASTContainedInClause) liraScriptNode;
            } else {
                ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) liraScriptNode;
                List list1;
                if (aSTContainedInClause != null) {
                    aSTRenameFilterParameter.setContainedInClause(aSTContainedInClause);
                    aSTContainedInClause = null;
                    list1 = super.parameters;
                } else {
                    list1 = super.parameters;
                }

                list1.add(aSTRenameFilterParameter);
            }

            liraScriptNode.execute(this, scriptEnvironment1);
        }
    }
}
