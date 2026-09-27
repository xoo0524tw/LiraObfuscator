package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;

public class FacetScriptASTQualifiedType extends FacetScriptSimpleNode {
    public int arrayDimensions;
    public static Map primitiveDescriptors;
    public ArrayList nameParts = new ArrayList();

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        TypeTextHolder typeTextHolder = (TypeTextHolder) facetScriptNode;
        typeTextHolder.setTypeText(this.toDescriptor());
    }

    public FacetScriptASTQualifiedType() {
        super(215);
    }

    public void incrementArrayDimensions() {
        this.arrayDimensions++;
    }

    public String toDescriptor() {
        StringBuilder stringBuilder = new StringBuilder();
        int ba = this.nameParts.size();
        if (ba != 0) {
            int bb = 0;
            int bd = bb;

            for (int i = this.arrayDimensions; bd < i; i = this.arrayDimensions) {
                stringBuilder.append("[");
                bd = ++bb;
            }

            if (ba == 1) {
                String string1 = (String) this.nameParts.get(0);
                String string = (String) primitiveDescriptors.get(string1);
                if (string != null) {
                    stringBuilder.append(string);
                } else {
                    stringBuilder.append("L");
                    stringBuilder.append(string1);
                    stringBuilder.append(";");
                }
            } else {
                stringBuilder.append("L");

                for (int i = 0; i < ba; i++) {
                    String string2 = (String) this.nameParts.get(i);
                    if (i > 0) {
                        stringBuilder.append("/");
                    }

                    stringBuilder.append(string2);
                }

                stringBuilder.append(";");
            }
        }

        return stringBuilder.toString();
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    public void addNamePart(Object object) {
        this.nameParts.add(object);
    }

    private static void staticInit() {
        primitiveDescriptors = FacetUtils.createHashMap(23);
        primitiveDescriptors.put("byte", "B");
        primitiveDescriptors.put("char", "C");
        primitiveDescriptors.put("double", "D");
        primitiveDescriptors.put("float", "F");
        primitiveDescriptors.put("int", "I");
        primitiveDescriptors.put("long", "J");
        primitiveDescriptors.put("short", "S");
        primitiveDescriptors.put("boolean", "Z");
    }
}
