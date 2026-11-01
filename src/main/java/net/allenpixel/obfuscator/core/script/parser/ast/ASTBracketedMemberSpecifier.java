package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.MemberSpecifierMatcher;

import java.io.IOException;

public class ASTBracketedMemberSpecifier extends OrSpecifierNode implements MemberSpecifierMatcher {
    @Override
    public boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws LiraException, IOException {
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
