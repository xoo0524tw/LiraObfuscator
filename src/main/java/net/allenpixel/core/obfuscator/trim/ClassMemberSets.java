package net.allenpixel.core.obfuscator.trim;

import net.allenpixel.core.classfile.FieldInfo;
import net.allenpixel.core.classfile.MethodInfo;
import net.allenpixel.core.classfile.ProgramClass;
import net.allenpixel.core.util.FacetUtils;

import java.util.Iterator;
import java.util.Set;

public class ClassMemberSets {
    public final Set classes;
    public final Set fields;
    public final Set methods;

    public Set getMethods() {
        return this.methods;
    }

    public void removeClass(ProgramClass programClass1) {
        this.classes.remove(programClass1);

        for (FieldInfo fieldInfo : programClass1.getFieldInfos()) {
            this.fields.remove(fieldInfo);
        }

        for (MethodInfo methodInfo1 : programClass1.getMethodInfos()) {
            this.methods.remove(methodInfo1);
        }
    }

    public boolean containsMethod(Object object) {
        return this.methods.contains(object);
    }

    public void retainAcceptedMembers(TrimProcessor trimProcessor1) {
        Iterator iterator = this.fields.iterator();

        while (iterator.hasNext()) {
            FieldInfo fieldInfo = (FieldInfo) iterator.next();
            if (!trimProcessor1.isFieldExcluded(fieldInfo)) {
                iterator.remove();
            }
        }

        Iterator iterator1 = this.methods.iterator();

        while (iterator1.hasNext()) {
            MethodInfo methodInfo1 = (MethodInfo) iterator1.next();
            if (!trimProcessor1.isMethodExcluded(methodInfo1)) {
                iterator1.remove();
            }
        }
    }

    public ClassMemberSets(Set set1, Set set2, Set set3) {
        this.classes = FacetUtils.createHashSetFrom(set1);
        this.fields = FacetUtils.createHashSetFrom(set2);
        this.methods = FacetUtils.createHashSetFrom(set3);
    }
}
