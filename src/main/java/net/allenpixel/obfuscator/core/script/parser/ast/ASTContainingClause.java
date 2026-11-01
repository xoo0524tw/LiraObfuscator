package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.DescribableSpec;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTContainingClause extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        if (this.jjtGetNumChildren() > 0) {
            this.jjtGetChild(0).execute(this, scriptEnvironment1);
        }

        ((ASTRenameFilterParameter) object).setContainingClause(this);
    }

    public final boolean containsMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws LiraException, IOException {
        return this.jjtGetNumChildren() > 0 ? ((ASTComplexMemberSpecifier) this.jjtGetChild(0)).hasMatchingMember(classFileBase, classHierarchyQuery) : true;
    }

    public String toScriptText() {
        java.lang.StringBuilder stringBuilder1 = null;
        StringBuilder stringBuilder = new StringBuilder();
        int flowPredicate = LiraScriptSimpleNode.getFlowPredicate();
        int bb = this.jjtGetNumChildren();
        int ba = flowPredicate;
        int bc = 0;

        while (true) {
            if (bc < bb) {
                DescribableSpec describableSpec = (DescribableSpec) this.jjtGetChild(bc);
                if (ba == 0) {
                    stringBuilder1 = stringBuilder;
                    if (ba != 0) {
                        break;
                    }

                    stringBuilder.append(describableSpec.getSpecText());
                    if (bc < bb - 1) {
                        stringBuilder.append(" && ");
                    }

                    bc++;
                }

                if (ba == 0) {
                    continue;
                }
            }

            stringBuilder1 = new StringBuilder().append("containing{").append(stringBuilder.toString()).append('}');
            break;
        }

        return stringBuilder1.toString();
    }

    public ASTContainingClause() {
        super(147);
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
