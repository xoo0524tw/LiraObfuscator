package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.MemberSpecifierMatcher;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTComplexMemberSpecifier extends LiraScriptSimpleNode implements MemberSpecifierMatcher {
    @Override
    public final boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws LiraException, IOException {
        return ((MemberSpecifierMatcher) this.jjtGetChild(0)).hasMatchingMember(classFileBase, classHierarchyQuery);
    }

    public ASTComplexMemberSpecifier() {
        super(149);
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
    }

    @Override
    public String getSpecText() {
        new StringBuffer();
        return ((MemberSpecifierMatcher) this.jjtGetChild(0)).getSpecText();
    }
}
