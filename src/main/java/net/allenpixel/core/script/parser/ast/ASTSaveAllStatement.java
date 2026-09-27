package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.log.MessageReporter;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.util.DialogCallback;

import java.io.File;
import java.io.IOException;

public class ASTSaveAllStatement extends SaveStatementNode {
    private static final String STATEMENT_NAME = "saveAll";

    @Override
    public String getStatementName() {
        return STATEMENT_NAME;
    }

    @Override
    public void saveClasses(
            ClassRepository classRepository1, File file1, MessageReporter messageReporter1, ScriptEnvironment scriptEnvironment1, DialogCallback dialogCallback1
    ) throws FacetException, IOException {
        classRepository1.saveAll(
                this.getArchiveCompression(),
                this.isDeleteEmptyDirectories(),
                this.isDeleteXmlComments(),
                this.getLastModifiedTime(),
                file1,
                messageReporter1,
                scriptEnvironment1,
                dialogCallback1
        );
    }
}
