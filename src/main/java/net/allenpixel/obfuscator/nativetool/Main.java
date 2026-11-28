package net.allenpixel.obfuscator.nativetool;

import java.util.*;
import net.allenpixel.obfuscator.vmtool.StubEmitter;
import net.allenpixel.obfuscator.vmtool.VmRewriter;

/** Command-line adapter for the shared VM then Native protection pipeline. */
public final class Main {
 private Main() {}
 public static void main(String[] args) throws Exception {
  Map<String,String> opts=new LinkedHashMap<>();
  Set<String> valid=ProtectionRequest.OPTION_NAMES;
  for(int i=0;i<args.length;i++) {
   if(args[i].equals("--help")){String version=Main.class.getPackage().getImplementationVersion();System.out.println("Lira "+(version==null?"development":version)+" Native/VM");System.out.println("--in jar --out jar [--select methods [--mapping log]] [--targets ...] [--cc zig|path] [--work dir] [--merge artifacts]"
           + " [--vm-select methods [--vm-mapping log]] [--vm-annotation fqcn] [--vm-suggest] [--vm-seed long] [--vm-no-shuffle] [--vm-no-fold] [--vm-nativeize-runtime]"
           + " [--vm-frame-mode fresh|arena] [--vm-invoke-mode legacy|typed-auto|typed-required] [--vm-field-mode legacy|typed-auto|typed-required]"
           + " [--native-mode legacy|direct-auto|direct-required|native-vm-auto|native-vm-required] [--native-vm-select methods] [--native-opt-profile balanced|speed|size] [--native-cache-dir dir] [--native-seed long] [--native-envelope-seed long]"
           + " [--classpath dependencies] [--policy bound-policy.json] [--profile protection-contract.json] [--report new-report.json]");
       System.out.println("VM + Native --merge requires the original --vm-seed and --native-envelope-seed.");return;}
   if(args[i].equals("--vm-no-shuffle")||args[i].equals("--vm-nativeize-runtime")||args[i].equals("--vm-no-fold")||args[i].equals("--vm-suggest")){if(opts.put(args[i].substring(2),"1")!=null)throw new IllegalArgumentException("Duplicate argument: "+args[i]);continue;}
   if(!args[i].startsWith("--")||!valid.contains(args[i].substring(2))||i+1==args.length)throw new IllegalArgumentException("Invalid argument: "+args[i]);
   String key=args[i].substring(2);if(opts.put(key,args[++i])!=null)throw new IllegalArgumentException("Duplicate argument: "+key);
  }
  ProtectionProcessor.process(new ProtectionRequest(opts));
 }
 static Set<String> javaOnlyRuntimeClasses(VmRewriter.Result vm, StubEmitter.FrameMode mode) {
  return ProtectionProcessor.javaOnlyRuntimeClasses(vm, mode);
 }
}
