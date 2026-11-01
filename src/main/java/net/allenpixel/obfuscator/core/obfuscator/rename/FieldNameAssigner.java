package net.allenpixel.obfuscator.core.obfuscator.rename;

import net.allenpixel.obfuscator.core.classfile.FieldInfo;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyNode;
import net.allenpixel.obfuscator.core.util.ListMultimap;
import net.allenpixel.obfuscator.core.util.SetMultiMap;
import net.allenpixel.obfuscator.core.util.TwoKeyMap;

import java.util.HashMap;
import java.util.Map;

public abstract class FieldNameAssigner {
    public ClassHierarchyNode currentClassNode;
    public int keepInnerClassInfoMode;
    public boolean randomizeNames;

    public FieldNameAssigner(int keepInnerClassInfoMode, boolean randomizeNames) {
        this.keepInnerClassInfoMode = keepInnerClassInfoMode;
        this.randomizeNames = randomizeNames;
    }

    public abstract String assignFieldName(
            ClassHierarchyNode classHierarchyNode,
            FieldInfo fieldInfo,
            String string,
            String string1,
            Map map1,
            ListMultimap listMultimap,
            ListMultimap listMultimap1,
            Map map2,
            boolean bl,
            Map map3,
            HashMap hashMap,
            SetMultiMap setMultiMap,
            TwoKeyMap twoKeyMap
    );
}
