package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.MemberSpecifierMatcher;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTComplexMemberSpecifier extends FacetScriptSimpleNode implements MemberSpecifierMatcher {
    @Override
    public final boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws FacetException, IOException {
        return ((MemberSpecifierMatcher) this.jjtGetChild(0)).hasMatchingMember(classFileBase, classHierarchyQuery);
    }

    public ASTComplexMemberSpecifier() {
        super(149);
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
    }

    @Override
    public String getSpecText() {
        new StringBuffer();
        return ((MemberSpecifierMatcher) this.jjtGetChild(0)).getSpecText();
    }
}
