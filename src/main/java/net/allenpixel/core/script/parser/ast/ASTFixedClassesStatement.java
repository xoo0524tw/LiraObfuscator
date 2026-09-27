package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;
import java.io.PrintWriter;

public class ASTFixedClassesStatement extends ParameterListStatement {
    @Override
    public void printStartMessage(Object object) {
        PrintWriter printWriter = ((ScriptEnvironment) object).getLogWriter();
        String string = FacetScriptSimpleNode.getTimestampPrefix() + " Setting fixed classes...";
        printWriter.println(string);
        System.out.println(string);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
        int ba = (Integer) object2;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int bc = (Integer) object1;
        int bb = (Integer) object3;
        scriptEnvironment1.addFixedClassesStatement(this);
        this.printMessageSummary(scriptEnvironment1, bc, ba, bb, "while executing");
    }

    @Override
    public String getStatementName() {
        return "fixedClasses";
    }

    public ASTFixedClassesStatement() {
        super(27);
    }
}
