package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.MethodArgsPattern;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.regex.Pattern;

public class LiraScriptASTMethodArguments extends LiraScriptSimpleNode implements TypeTextHolder {
    public ArrayList argumentTypes = new ArrayList();
    public ArrayList argumentAnnotations = new ArrayList();

    public Pattern buildArgsRegex() {
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("\\(");
        Iterator iterator = this.argumentTypes.iterator();

        while (iterator.hasNext()) {
            String string = (String) iterator.next();
            if (string.equals("*")) {
                if (this.argumentTypes.size() == 1) {
                    stringBuilder.append(".*");
                } else {
                    stringBuilder.append("((\\[*)(([BCDFIJSZ]|L[^;]+;)))");
                }
            } else if (string.equals("?")) {
                stringBuilder.append("((\\[*)(([BCDFIJSZ]|L[^;]+;)))");
            } else {
                stringBuilder.append(escapeRegexChars(string));
            }
        }

        stringBuilder.append("\\)");
        return Pattern.compile(stringBuilder.toString());
    }

    public String buildArgsDescriptor() {
        StringBuffer stringBuffer = new StringBuffer();
        stringBuffer.append('(');
        StringBuffer stringBuffer1;
        if (this.argumentTypes != null) {
            int ba = this.argumentTypes.size();

            for (int i = 0; i < ba; i++) {
                String string = (String) this.argumentTypes.get(i);
                stringBuffer.append(string);
            }

            stringBuffer1 = stringBuffer;
            byte bd = 41;
        } else {
            stringBuffer1 = stringBuffer;
            byte bc = 41;
        }

        stringBuffer1.append(')');
        return stringBuffer.toString();
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        MethodSignatureNodeBase methodSignatureNodeBase = (MethodSignatureNodeBase) liraScriptNode;
        methodSignatureNodeBase.setParameterAnnotations(((net.allenpixel.obfuscator.core.script.parser.ast.ASTComplexAnnotationSpecifier[]) (this.argumentAnnotations.toArray(new ASTComplexAnnotationSpecifier[this.argumentAnnotations.size()]))));
        methodSignatureNodeBase.setArgsPattern(new MethodArgsPattern(this.argumentTypes.size(), this.buildArgsDescriptor(), this.buildArgsRegex()));
    }

    public LiraScriptASTMethodArguments() {
        super(213);
    }

    @Override
    public void setTypeText(Object object) {
        this.argumentTypes.add(object);
    }

    public static String escapeRegexChars(String string) {
        StringBuilder stringBuilder = new StringBuilder();

        for (int i = 0; i < string.length(); i++) {
            char ba = string.charAt(i);
            switch (ba) {
                case '$':
                    stringBuilder.append("\\$");
                    break;
                case '[':
                    stringBuilder.append("\\[");
                    break;
                default:
                    stringBuilder.append(ba);
            }
        }

        return stringBuilder.toString();
    }

    public void addArgumentAnnotation(Object object) {
        this.argumentAnnotations.add(object);
    }
}
