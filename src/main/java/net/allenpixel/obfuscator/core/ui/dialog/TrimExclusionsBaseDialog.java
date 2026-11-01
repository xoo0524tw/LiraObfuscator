package net.allenpixel.obfuscator.core.ui.dialog;

import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.obfuscator.core.config.TrimExcludeSettings;
import net.allenpixel.obfuscator.core.config.TrimOptions;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.ast.ASTTrimExcludeStatement;
import net.allenpixel.obfuscator.core.script.parser.ast.ParameterListStatement;
import net.allenpixel.obfuscator.core.ui.GuiMessageReporter;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.util.DialogCallback;

import java.io.IOException;
import java.util.List;
import java.util.Vector;
import javax.swing.JButton;

public abstract class TrimExclusionsBaseDialog extends TrimExclusionsDialogBase {
    public JButton testBtn;

    public TrimExclusionsBaseDialog(
            String string,
            LiraMainWindow liraMainWindow,
            List list1,
            TrimExcludeSettings trimExcludeSettings1,
            ClassRepository classRepository1,
            TrimOptions trimOptions1,
            ScriptEnvironment scriptEnvironment1,
            DialogCallback dialogCallback1
    ) throws LiraException, IOException {
        super(string, liraMainWindow, list1, trimExcludeSettings1, classRepository1, trimOptions1, scriptEnvironment1, dialogCallback1);
    }

    public final void runTestTrim() throws LiraException, IOException {
        this.saveParameters();
        List list1 = super.wizardSettings.getEntryList();
        if (super.classRepository.hasNoClassesOpened()) {
            new MessageBoxDialog(this, "No classes opened", "The are no classes opened. Use the \"File | Open\" menu on the Browser window.");
        } else if (!super.classRepository.hasProgramClasses()) {
            new MessageBoxDialog(
                    this,
                    "Only module-info.class files opened",
                    "The are no classes other than module-info opened. Use the \"File | Open\" menu on the Browser window."
            );
        } else {
            Vector vector = new Vector(1);
            String string = ASTTrimExcludeStatement.formatTrimExcludeStatement(list1, 12);
            if (string != null) {
                ParameterListStatement parameterListStatement;
                try {
                    parameterListStatement = ASTTrimExcludeStatement.parseDefaultTrimExclude(string, super.scriptEnvironment);
                } catch (LiraProcessingException liraProcessingException) {
                    super.scriptEnvironment.logWarning(liraProcessingException.getMessage());
                    new MessageBoxDialog(this, "Error", "Unexpected error in exclude parameters. (3) See the log for more detail.");
                    return;
                }

                vector.addElement(parameterListStatement);
            }

            GuiMessageReporter guiMessageReporter = new GuiMessageReporter(this, super.scriptEnvironment);
            ExclusionDialogCallback exclusionDialogCallback = new ExclusionDialogCallback(this);
            TestTrimReportTask testTrimReportTask = new TestTrimReportTask(this, vector, guiMessageReporter, exclusionDialogCallback);
            this.showWaitCursor();
            new Thread(testTrimReportTask).start();
        }
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void staticInit() {
    }
}
