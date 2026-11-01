package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.FileFilterComponentSink;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTAndFileFilterComponent extends LiraScriptSimpleNode implements FileFilterComponentSink {
    @Override
    public void addFileFilterComponent(Object object) {
        FileFilterNodeBase fileFilterNodeBase = (FileFilterNodeBase) object;
        ((ASTFileFilter) this.jjtGetParent()).addAndTerm(fileFilterNodeBase);
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetNumChildren();
        ((FileFilterNodeBase) this.jjtGetChild(0)).execute(this, scriptEnvironment1);
    }

    public ASTAndFileFilterComponent() {
        super(10);
    }
}
