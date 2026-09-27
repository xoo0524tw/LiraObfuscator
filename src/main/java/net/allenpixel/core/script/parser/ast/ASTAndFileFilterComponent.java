package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.FileFilterComponentSink;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTAndFileFilterComponent extends FacetScriptSimpleNode implements FileFilterComponentSink {
    @Override
    public void addFileFilterComponent(Object object) {
        FileFilterNodeBase fileFilterNodeBase = (FileFilterNodeBase) object;
        ((ASTFileFilter) this.jjtGetParent()).addAndTerm(fileFilterNodeBase);
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetNumChildren();
        ((FileFilterNodeBase) this.jjtGetChild(0)).execute(this, scriptEnvironment1);
    }

    public ASTAndFileFilterComponent() {
        super(10);
    }
}
