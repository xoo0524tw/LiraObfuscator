package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTObfuscateReferencesExcludeStatement extends ContainedInStatementBase {
    public ASTObfuscateReferencesExcludeStatement() {
        super(32);
    }

    @Override
    public void printStartMessage(Object object) {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Setting obfuscate reference exclusions...";
        scriptEnvironment1.getLogWriter().println(string);
        System.out.println(string);
    }

    @Override
    public String getStatementName() {
        return "obfuscateReferencesExclude";
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        int ba = (Integer) object1;
        int bc = (Integer) object2;
        int bb = (Integer) object3;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        scriptEnvironment1.addObfuscateReferencesExcludeStatement(this);
        this.printMessageSummary(scriptEnvironment1, ba, bc, bb, "while executing");
    }
}
