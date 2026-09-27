package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.PackageNamePattern;
import net.allenpixel.core.obfuscator.exclude.SimpleNamePattern;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTStandAloneAnnotation extends FacetScriptSimpleNode implements TypeTextHolder {
    public String annotationName;

    public ASTStandAloneAnnotation() {
        super(178);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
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
