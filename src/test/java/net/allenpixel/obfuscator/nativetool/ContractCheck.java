package net.allenpixel.obfuscator.nativetool;

import net.allenpixel.obfuscator.nativetool.contract.*;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import org.objectweb.asm.*;
import java.nio.file.*;
import java.util.*;

/** Contract counterexamples, intentionally malformed original bodies, and downgrade attempts. */
public final class ContractCheck {
    private static int count;
    interface Action { void run() throws Exception; }
    private static void refuses(Action action) throws Exception {
        try { action.run(); } catch (IllegalArgumentException e) { count++; return; }
        throw new AssertionError("Invalid contract accepted");
    }
    private static void refuses(String phase,String code,Action action) throws Exception {
        try { action.run(); }
        catch (CapabilityRejected e) {
            if (!phase.equals(e.phase) || !code.equals(e.code)) throw new AssertionError("Wrong typed rejection",e);
            count++; return;
        }
        throw new AssertionError("Expected "+phase+"/"+code);
    }
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("lira-contract-");
        try {
            receiverFrames(dir);
            for (String json : List.of("{\"a\":1,\"a\":2}", "{\"a\":1,}", "[1,]", "01", "{\"a\":\"\n\"}", "true false", "[", "{", "\"\\uZZZZ\""))
                refuses(() -> Json.parse(json));
            String hash = "a".repeat(64), method = "sample/Owner#m#()I";
            Map<String,Object> region = new LinkedHashMap<>(Map.of("id", "r1", "methods", List.of(method), "minimum", "java-vm", "allowedBackends", List.of("java-vm", "native-vm")));
            Map<String,Object> root = new LinkedHashMap<>(Map.of("schema", "lira-policy/1", "inputSha256", hash, "profile", "legacy-validation", "regions", List.of(region)));
            Path policyPath = dir.resolve("policy.json");
            Action write = () -> Files.writeString(policyPath, Json.write(root));
            write.run(); Policy policy = Policy.read(policyPath, hash); policy.verify(Map.of(method,"java-vm")); count++;
            refuses("policy","POLICY_MISSING_COVERAGE",() -> policy.verify(Map.of()));
            refuses("policy","POLICY_BACKEND_MISMATCH",() -> policy.verify(Map.of(method,"legacy-native")));
            refuses("policy","POLICY_INPUT_MISMATCH",() -> Policy.read(policyPath,"b".repeat(64)));
            Path selection = dir.resolve("selection.txt");
            Files.writeString(selection,"wrong\n"); refuses("selection","SELECTION_IDENTITY_INVALID",() -> Selection.read(selection,null));
            Files.writeString(selection,""); refuses("selection","SELECTION_EMPTY",() -> Selection.read(selection,null));
            Files.writeString(selection,method+"\n");
            Path mapping = dir.resolve("mapping.txt"); Files.writeString(mapping,"");
            refuses("selection","SELECTION_UNMATCHED",() -> Selection.read(selection,mapping));
            refuses(() -> policy.verify(Map.of()));
            refuses(() -> policy.verify(Map.of(method,"legacy-native")));
            refuses(() -> Policy.read(policyPath, "b".repeat(64)));
            root.put("unknown", true); write.run(); refuses(() -> Policy.read(policyPath, hash)); root.remove("unknown");
            root.put("schema", "lira-policy/99"); write.run(); refuses(() -> Policy.read(policyPath, hash)); root.put("schema", "lira-policy/1");
            root.put("regions", List.of(region, region)); write.run(); refuses(() -> Policy.read(policyPath, hash));
            Map<String,Object> other = new LinkedHashMap<>(region); other.put("id", "r2"); other.put("minimum", "native"); other.put("allowedBackends", List.of("legacy-native"));
            root.put("regions", List.of(region, other)); write.run(); refuses(() -> Policy.read(policyPath, hash));
            root.put("regions", List.of(region)); root.put("profile", "critical"); write.run();
            Policy critical = Policy.read(policyPath, hash); refuses(() -> critical.verify(Map.of(method,"java-vm")));
            critical.verify(Map.of(method,"native-vm")); count++;
            for (String identity : List.of("C#m#()Igarbage", "C#*#()V", "C#m#bad", "C#m#(I", "C#m#(V)V", "C#m#()[V", "C#m#()L;")) refuses(() -> Policy.identity(identity));
            for (String kind : List.of("underflow", "max-stack", "local", "wrong-kind", "bad-branch", "bad-handler")) {
                byte[] bytes = malformed(kind);
                ClassFile cf = net.allenpixel.obfuscator.nativetool.classfile.ClassReader.parse(bytes);
                for (String backend : List.of("vm", "native")) {
                    try { BytecodeGuard.verify(cf, cf.findMethod("m","()I"), backend); }
                    catch (CapabilityRejected e) { if (!e.code.equals("INVALID_BYTECODE")) throw e; count++; continue; }
                    throw new AssertionError("Accepted malformed " + kind + " on " + backend);
                }
            }
            for(String kind:List.of("underflow","max-stack","local","wrong-kind","bad-branch","bad-handler","valid-no-init","optional-signatures","optional-invalid","missing-super","missing-interface","interface","static-get-class","interface-static-get-class")) {
                Path candidate=dir.resolve(kind+".jar");
                try(var jar=new java.util.jar.JarOutputStream(Files.newOutputStream(candidate))) {
                    jar.putNextEntry(new java.util.jar.JarEntry("sample/Owner.class"));jar.write(malformed(kind));jar.closeEntry();
                }
                boolean rejected=false;
                try { BytecodeGuard.verifyCandidate(candidate,Set.of("sample/Owner")); }
                catch(IllegalStateException expected) { rejected=true; }
                boolean valid=List.of("valid-no-init","optional-signatures","interface","static-get-class","interface-static-get-class").contains(kind);
                if(rejected==valid)throw new AssertionError("Candidate verification: "+kind);
                if(valid || kind.equals("optional-invalid")) {
                    ClassFile cf=net.allenpixel.obfuscator.nativetool.classfile.ClassReader.parse(malformed(kind));
                    try(var scope=BytecodeGuard.input(candidate.toString())) {
                        for(String backend:List.of("vm","native")) {
                            if(valid) BytecodeGuard.verify(cf,cf.findMethod("m","()I"),backend);
                            else refuses("eligibility","INVALID_BYTECODE",() -> BytecodeGuard.verify(cf,cf.findMethod("m","()I"),backend));
                        }
                    }
                }
                count++;
            }
            Path profilePath = dir.resolve("profile.json");
            Map<String,Object> profile = profile(hash);
            Files.writeString(profilePath, Json.write(profile)); ProtectionProfile.read(profilePath); count++;
            profile.put("toolsUsed", List.of("undeclared")); Files.writeString(profilePath, Json.write(profile)); refuses(() -> ProtectionProfile.read(profilePath));
            profile.put("toolsUsed", List.of("javap")); profile.put("holdoutSeeds", List.of(1L, 2L)); Files.writeString(profilePath, Json.write(profile)); refuses(() -> ProtectionProfile.read(profilePath));
            profile.put("holdoutSeeds", List.of(9L)); Files.writeString(profilePath, Json.write(profile)); refuses(() -> ProtectionProfile.read(profilePath));
            profile.put("holdoutSeeds", List.of(9L,10L)); profile.put("status", "passed"); Files.writeString(profilePath, Json.write(profile)); refuses(() -> ProtectionProfile.read(profilePath));
            System.out.println("Contract checks passed: " + count);
        } finally {
            try (var paths = Files.walk(dir)) { for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }
    private static Map<String,Object> profile(String hash) {
        Map<String,Object> p = new LinkedHashMap<>();
        p.put("schema","lira-protection-profile/1"); p.put("id","static-contract-v1"); p.put("version",1L); p.put("policyProfile","legacy-validation");
        p.put("tools",List.of(Map.of("id","javap","version","17", "sha256",hash,"capabilities",List.of("java-bytecode")))); p.put("toolsUsed",List.of("javap"));
        p.put("trainingSeeds",List.of(1L,2L,3L,4L,5L,6L,7L,8L)); p.put("holdoutSeeds",List.of(9L,10L));
        p.put("wallSeconds",600L); p.put("cpuSeconds",600L); p.put("humanMinutes",30L);
        p.put("oracle",Map.of("id","differential/fixtures.json","sha256",hash,"success","independent-reconstruction-passes-heldout-corpus"));
        p.put("failureCriteria",List.of("missing-requested-coverage","policy-downgrade","accepted-invalid-input","accepted-tamper","holdout-reconstruction-within-budget","infrastructure-is-inconclusive"));
        p.put("status","not-evaluated"); return p;
    }
    private static void receiverFrames(Path dir) throws Exception {
        ClassWriter base = new ClassWriter(0);
        base.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "sample/Base", null, "java/lang/Object", null);
        base.visitField(Opcodes.ACC_PROTECTED,"wide","J",null,null).visitEnd();
        base.visitField(Opcodes.ACC_PUBLIC,"unused","Labsent/Missing;",null,null).visitEnd();
        for (String desc : List.of("()J", "(JD)J")) {
            MethodVisitor mv = base.visitMethod(Opcodes.ACC_PROTECTED,"answer",desc,null,null);
            mv.visitCode(); mv.visitInsn(Opcodes.LCONST_0); mv.visitInsn(Opcodes.LRETURN);
            mv.visitMaxs(2,desc.equals("()J") ? 1 : 5); mv.visitEnd();
        }
        base.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_NATIVE,"optional","()Labsent/Missing;",null,null).visitEnd();
        base.visitEnd();
        ClassWriter owner = new ClassWriter(0);
        owner.visit(Opcodes.V1_8,Opcodes.ACC_PUBLIC,"probe/Owner",null,"sample/Base",null);
        for (String name : List.of("zero", "wide", "put", "get", "indexed", "wide-local", "ldc-long", "ldc-double")) {
            String desc = name.equals("wide") ? "(Lprobe/Owner;JD)J" : name.equals("indexed") ? "(IIIIIILprobe/Owner;)J" : "(Lprobe/Owner;)J";
            MethodVisitor mv = owner.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,name,desc,null,null);
            mv.visitCode(); mv.visitVarInsn(Opcodes.ALOAD,name.equals("indexed") ? 6 : 0);
            if (name.equals("wide-local")) { mv.visitVarInsn(Opcodes.ASTORE,256); mv.visitVarInsn(Opcodes.ALOAD,256); }
            if (name.equals("wide")) { mv.visitVarInsn(Opcodes.LLOAD,1); mv.visitVarInsn(Opcodes.DLOAD,3); }
            if (name.equals("put")) {
                mv.visitInsn(Opcodes.LCONST_0); mv.visitFieldInsn(Opcodes.PUTFIELD,"sample/Base","wide","J"); mv.visitInsn(Opcodes.LCONST_0);
            } else if (List.of("get", "indexed", "wide-local").contains(name)) mv.visitFieldInsn(Opcodes.GETFIELD,"sample/Base","wide","J");
            else mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"sample/Base","answer",name.equals("wide") ? "(JD)J" : "()J",false);
            if(name.equals("ldc-long")) { mv.visitLdcInsn(1234567890123L); mv.visitInsn(Opcodes.LADD); }
            if(name.equals("ldc-double")) { mv.visitLdcInsn(12345.6789); mv.visitInsn(Opcodes.POP2); }
            mv.visitInsn(Opcodes.LRETURN); mv.visitMaxs(5,name.equals("wide-local") ? 257 : name.equals("indexed") ? 7 : name.equals("wide") ? 5 : 1); mv.visitEnd();
        }
        owner.visitEnd();
        Path input = dir.resolve("receivers.jar");
        try (var jar = new java.util.jar.JarOutputStream(Files.newOutputStream(input))) {
            for (var entry : Map.of("sample/Base.class",base.toByteArray(),"probe/Owner.class",owner.toByteArray()).entrySet()) {
                jar.putNextEntry(new java.util.jar.JarEntry(entry.getKey())); jar.write(entry.getValue()); jar.closeEntry();
            }
        }
        ClassFile cf = net.allenpixel.obfuscator.nativetool.classfile.ClassReader.parse(owner.toByteArray());
        try (var scope = BytecodeGuard.input(input.toString())) {
            for (String name : List.of("zero", "wide", "put", "get", "indexed", "wide-local", "ldc-long", "ldc-double")) {
                String desc = name.equals("wide") ? "(Lprobe/Owner;JD)J" : name.equals("indexed") ? "(IIIIIILprobe/Owner;)J" : "(Lprobe/Owner;)J";
                int pc = name.equals("wide-local") ? 9 : name.equals("indexed") ? 2 : name.equals("wide") ? 3 : name.equals("put") ? 2 : 1;
                String[] types = BytecodeGuard.verifierReceivers(cf,cf.findMethod(name,desc),new int[]{pc});
                if (types == null || !"probe/Owner".equals(types[0])) throw new AssertionError("Lost receiver at " + name);
                count++;
            }
            for (boolean field : List.of(true,false)) {
                String receiver = BytecodeGuard.declaringAwareReceiver("probe/Owner","sample/Base",field ? "wide" : "answer",field ? "J" : "()J",field);
                if (!"probe/Owner".equals(receiver)) throw new AssertionError("Optional signature loaded by receiver metadata");
                count++;
            }
        }
    }
    private static byte[] malformed(String kind) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | (kind.startsWith("interface") ? Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT : 0),
                "sample/Owner", null, kind.equals("missing-super") ? "absent/Base" : "java/lang/Object",
                kind.equals("missing-interface") ? new String[]{"absent/Face"} : null);
        if(kind.endsWith("static-get-class")) {
            MethodVisitor shadow=cw.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"getClass","()Ljava/lang/Class;",null,null);
            shadow.visitCode();shadow.visitInsn(Opcodes.ACONST_NULL);shadow.visitInsn(Opcodes.ARETURN);shadow.visitMaxs(1,0);shadow.visitEnd();
        }
        if(kind.startsWith("optional-")) {
            cw.visitField(Opcodes.ACC_PUBLIC,"unusedField","Labsent/Missing;",null,null).visitEnd();
            cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_NATIVE,"unused","(Labsent/Missing;)Labsent/Missing;",null,null).visitEnd();
            MethodVisitor ctor=cw.visitMethod(Opcodes.ACC_PUBLIC,"<init>","(Labsent/Missing;)V",null,null);
            ctor.visitCode(); ctor.visitVarInsn(Opcodes.ALOAD,0);
            ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,"java/lang/Object","<init>","()V",false);
            ctor.visitInsn(Opcodes.RETURN);ctor.visitMaxs(1,2);ctor.visitEnd();
        }
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"m","()I",null,null); mv.visitCode();
        Label start = new Label(), end = new Label(); mv.visitLabel(start);
        if (kind.equals("local")) mv.visitVarInsn(Opcodes.ILOAD,10);
        else if (kind.equals("wrong-kind")) mv.visitInsn(Opcodes.ACONST_NULL);
        else if (kind.equals("bad-branch")) mv.visitJumpInsn(Opcodes.GOTO,end);
        else if (!kind.equals("underflow") && !kind.equals("optional-invalid")) mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN); mv.visitLabel(end);
        if (kind.equals("bad-handler")) mv.visitTryCatchBlock(end,start,end,"java/lang/Exception");
        mv.visitMaxs(kind.equals("max-stack")?0:1,0); mv.visitEnd();
        if(kind.equals("valid-no-init")) {
            MethodVisitor init=cw.visitMethod(Opcodes.ACC_STATIC,"<clinit>","()V",null,null);init.visitCode();
            init.visitTypeInsn(Opcodes.NEW,"java/lang/AssertionError");init.visitInsn(Opcodes.DUP);
            init.visitMethodInsn(Opcodes.INVOKESPECIAL,"java/lang/AssertionError","<init>","()V",false);init.visitInsn(Opcodes.ATHROW);
            init.visitMaxs(2,0);init.visitEnd();
        }
        cw.visitEnd(); return cw.toByteArray();
    }
}
