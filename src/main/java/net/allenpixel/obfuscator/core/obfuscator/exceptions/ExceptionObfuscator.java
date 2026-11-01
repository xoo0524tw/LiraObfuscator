package net.allenpixel.obfuscator.core.obfuscator.exceptions;

import net.allenpixel.obfuscator.core.classfile.ClassMemberRef;
import net.allenpixel.obfuscator.core.classfile.MethodInfo;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.classfile.attribute.CodeAttributeBody;
import net.allenpixel.obfuscator.core.classfile.attribute.ExceptionTableEntry;
import net.allenpixel.obfuscator.core.classfile.constpool.ResolvedMethodRef;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassMemberLookup;
import net.allenpixel.obfuscator.core.classfile.hierarchy.CommonSuperTypeResolver;
import net.allenpixel.obfuscator.core.classfile.hierarchy.InheritedMemberAnalyzer;
import net.allenpixel.obfuscator.core.classfile.insn.CodeInsertion;
import net.allenpixel.obfuscator.core.classfile.insn.ConstantRefInstruction;
import net.allenpixel.obfuscator.core.classfile.insn.ExceptionHandlerSpec;
import net.allenpixel.obfuscator.core.classfile.insn.Instruction;
import net.allenpixel.obfuscator.core.classfile.insn.LocalVariableList;
import net.allenpixel.obfuscator.core.classfile.insn.MethodBytecode;
import net.allenpixel.obfuscator.core.classfile.insn.SimpleInstruction;
import net.allenpixel.obfuscator.core.config.HiddenOptionFlags;
import net.allenpixel.obfuscator.core.config.IgnoreMissingReferencesSpec;
import net.allenpixel.obfuscator.core.engine.ProcessingStatistics;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.util.NestedMultiMap;
import net.allenpixel.obfuscator.core.util.ObjectPair;
import net.allenpixel.obfuscator.core.util.PairValueMap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public class ExceptionObfuscator {
    public static void obfuscateExceptionHandlers(
            ProgramClass programClass1,
            Set set1,
            NestedMultiMap nestedMultiMap,
            Map map1,
            PairValueMap pairValueMap,
            List list1,
            CommonSuperTypeResolver commonSuperTypeResolver1,
            ProcessingStatistics processingStatistics1,
            InheritedMemberAnalyzer inheritedMemberAnalyzer,
            ClassMemberLookup classMemberLookup1,
            ScriptEnvironment scriptEnvironment1
    ) throws LiraException, IOException {
        IgnoreMissingReferencesSpec ignoreMissingReferencesSpec1 = scriptEnvironment1 == null ? null : scriptEnvironment1.getIgnoreMissingReferencesSpec();
        ArrayList arrayList = new ArrayList();
        ConstantRefInstruction constantRefInstruction = null;
        ClassMemberRef classMemberRef = null;
        Set set2;
        if (processingStatistics1.meetsFullSizeThreshold()) {
            if (!HiddenOptionFlags.SKIP_EXCEPTION_HANDLER_OBFUSCATION) {
                String string = null;
                Iterator iterator = pairValueMap.entrySet().iterator();

                while (iterator.hasNext()) {
                    Entry entry = (Entry) iterator.next();
                    List list2 = (List) ((ObjectPair) entry.getValue()).getSecond();
                    Iterator iterator1 = list2.iterator();

                    while (iterator1.hasNext()) {
                        ExceptionTableEntry exceptionTableEntry1 = (ExceptionTableEntry) iterator1.next();
                        String string1 = exceptionTableEntry1.getCatchTypeName();
                        if (string == null) {
                            string = 'L' + string1 + ';';
                        } else if (ignoreMissingReferencesSpec1 == null
                                || !ignoreMissingReferencesSpec1.isClassIgnored(string1)
                                && !ignoreMissingReferencesSpec1.isClassIgnored(string.substring(1, string.length() - 1))) {
                            string = commonSuperTypeResolver1.getCommonSuperType(string, 'L' + string1 + ';', "Exception Obfuscation");
                        } else {
                            string = "Ljava/lang/Throwable;";
                        }
                    }
                }

                String string2 = '(' + string + ')' + string;
                LocalVariableList localVariableList1 = new LocalVariableList(true, string2, 5);
                ArrayList arrayList1 = new ArrayList();
                arrayList1.add(Instruction.createObjectLoad(0, localVariableList1, 8));
                arrayList1.add(SimpleInstruction.forOpcode(176));
                ExceptionHandlerSpec[] exceptionHandlerSpecs = new ExceptionHandlerSpec[0];
                MethodInfo methodInfo1 = programClass1.createUniquelyNamedStaticMethod(
                        string2,
                        arrayList1,
                        1,
                        1,
                        1,
                        localVariableList1,
                        exceptionHandlerSpecs,
                        "Exception Obfuscation",
                        list1,
                        inheritedMemberAnalyzer,
                        classMemberLookup1,
                        8
                );
                set1.add(methodInfo1);
                ResolvedMethodRef resolvedMethodRef = programClass1.addMethodRef(methodInfo1, list1);
                constantRefInstruction = new ConstantRefInstruction(184, resolvedMethodRef);
                arrayList.add(constantRefInstruction);
                classMemberRef = new ClassMemberRef(methodInfo1, programClass1);
                set2 = pairValueMap.entrySet();
            } else {
                set2 = pairValueMap.entrySet();
            }
        } else {
            set2 = pairValueMap.entrySet();
        }

        Iterator iterator2 = set2.iterator();

        while (iterator2.hasNext()) {
            Entry entry1 = (Entry) iterator2.next();
            MethodBytecode methodBytecode1 = (MethodBytecode) entry1.getKey();
            List list3 = (List) ((ObjectPair) entry1.getValue()).getFirst();
            if (arrayList.size() > 0) {
                Iterator iterator3 = list3.iterator();

                while (iterator3.hasNext()) {
                    CodeInsertion codeInsertion = (CodeInsertion) iterator3.next();
                    codeInsertion.insertBeforeOpcode(arrayList);
                }
            }

            List list4 = (List) ((ObjectPair) entry1.getValue()).getSecond();
            methodBytecode1.applyCodeInsertions(list3, "Exception Obfuscation");
            ((CodeAttributeBody) methodBytecode1.getParent()).insertExceptionTableEntries(true, list4, scriptEnvironment1);
            methodBytecode1.setModified(true);
            if (nestedMultiMap != null
                    && classMemberRef != null
                    && constantRefInstruction != null
                    && map1 != null
                    && map1.containsKey(methodBytecode1.getMethod())) {
                nestedMultiMap.addValue(classMemberRef, methodBytecode1, constantRefInstruction);
            }
        }
    }

    private ExceptionObfuscator() {
    }
}
