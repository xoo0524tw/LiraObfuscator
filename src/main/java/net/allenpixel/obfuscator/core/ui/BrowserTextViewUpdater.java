package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.GuiResources;
import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.FieldInfo;
import net.allenpixel.obfuscator.core.classfile.MethodInfo;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.config.HiddenOptionFlags;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.exceptions.LiraProcessingException;
import net.allenpixel.obfuscator.core.ui.component.EdtCallback;
import net.allenpixel.obfuscator.core.ui.component.EdtCallbackInvoker;
import net.allenpixel.obfuscator.core.ui.component.SelectionHolder;
import net.allenpixel.obfuscator.core.ui.component.LiraScrollPane;
import net.allenpixel.obfuscator.core.util.MutableInt;
import net.allenpixel.obfuscator.core.util.NodeVisitor;
import net.allenpixel.obfuscator.core.util.ObservableModel;

import java.io.IOException;
import javax.swing.JTextArea;

public class BrowserTextViewUpdater implements NodeVisitor, EdtCallback {
    public static final String LINE_SEPARATOR = HiddenOptionFlags.LINE_SEPARATOR;
    public static final String TRUNCATED_NOTICE = LINE_SEPARATOR + LINE_SEPARATOR + "Only the first " + 512000 + " bytes shown";
    public SelectionHolder selectionHolder;
    public JTextArea textArea;
    public LiraScrollPane scrollPane;

    @Override
    public void handleChangeOnEdt(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
        ClassFileComponent classFileComponent = (ClassFileComponent) ((SelectionHolder) object).getSelectedNode();
        if (classFileComponent != null) {
            if (object1 != null && object1 instanceof MutableInt && ((MutableInt) object1).getValue() == 3 && classFileComponent instanceof ProgramClass) {
                return;
            }

            try {
                String string = classFileComponent.formatDeclaration();
                String string1;
                char ba;
                char bb;
                if (string.length() > 512000) {
                    string = string.substring(0, 512000) + TRUNCATED_NOTICE;
                    string1 = string;
                    ba = 0;
                    bb = '?';
                } else {
                    string1 = string;
                    ba = 0;
                    bb = '?';
                }

                string = string1.replace(ba, bb);
                this.textArea.setText(string);
                this.textArea.setCaretPosition(0);
                if (classFileComponent instanceof ProgramClass) {
                    this.textArea.setToolTipText(GuiResources.getTooltipText("BROWSER_VIEW_CLASS"));
                } else if (classFileComponent instanceof FieldInfo) {
                    this.textArea.setToolTipText(GuiResources.getTooltipText("BROWSER_VIEW_FIELD"));
                } else if (classFileComponent instanceof MethodInfo) {
                    this.textArea.setToolTipText(GuiResources.getTooltipText("BROWSER_VIEW_METHOD"));
                } else {
                    this.textArea.setToolTipText("");
                }
            } catch (LiraProcessingException liraProcessingException) {
            }
        } else {
            this.textArea.setText("");
        }
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException {
        new EdtCallbackInvoker(this, observableModel1, object, object1, object2);
    }

    public BrowserTextViewUpdater(SelectionHolder selectionHolder1, JTextArea jTextArea, LiraScrollPane liraScrollPane) {
        this.selectionHolder = selectionHolder1;
        this.textArea = jTextArea;
        this.scrollPane = liraScrollPane;
        this.textArea.setEditable(false);
        selectionHolder1.addObserver(this);
    }
}
