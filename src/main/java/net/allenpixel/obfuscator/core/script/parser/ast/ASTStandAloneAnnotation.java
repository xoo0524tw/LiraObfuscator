package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.PackageNamePattern;
import net.allenpixel.obfuscator.core.obfuscator.exclude.SimpleNamePattern;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTStandAloneAnnotation extends LiraScriptSimpleNode implements TypeTextHolder {
    public String annotationName;

    public ASTStandAloneAnnotation() {
        super(178);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        this.jjtGetNumChildren();
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) object;
        if (this.annotationName != null) {
            aSTRenameFilterParameter.markStandaloneAnnotation();
            String string = ClassFileBase.getPackagePath(this.annotationName);
            String string1 = ClassFileBase.stripPackage(this.annotationName);
            if (string.length() > 0) {
                PackageNamePattern packageNamePattern = new PackageNamePattern(string);
                aSTRenameFilterParameter.setPackagePattern(packageNamePattern);
            }

            ASTRenameFilterParameter aSTRenameFilterParameter1;
            String string2;
            if (string1.length() > 0) {
                SimpleNamePattern simpleNamePattern = new SimpleNamePattern(string1);
                aSTRenameFilterParameter.setClassNamePattern(simpleNamePattern);
                aSTRenameFilterParameter1 = aSTRenameFilterParameter;
                string2 = "java/lang/annotation/Annotation";
            } else {
                aSTRenameFilterParameter1 = aSTRenameFilterParameter;
                string2 = "java/lang/annotation/Annotation";
            }

            aSTRenameFilterParameter1.addImplementsName(string2);
            aSTRenameFilterParameter.addImplementsAnnotation(null);
            aSTRenameFilterParameter.addClassModifier("annotation");
        }
    }

    @Override
    public void setTypeText(Object object) {
        this.annotationName = (String) object;
    }
}
