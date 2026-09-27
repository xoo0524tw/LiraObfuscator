package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.MemberSpecifierMatcher;

import java.io.IOException;

public class ASTBracketedMemberSpecifier extends OrSpecifierNode implements MemberSpecifierMatcher {
    @Override
    public boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws FacetException, IOException {
        boolean bl = false;
        int ba = this.children.length;

        for (int i = 0; i < ba; i++) {
            if (((MemberSpecifierMatcher) this.children[i]).hasMatchingMember(classFileBase, classHierarchyQuery)) {
                bl = true;
                break;
            }
        }

        return super.negated ^ bl;
    }

    public ASTBracketedMemberSpecifier() {
        super(150);
    }
}
