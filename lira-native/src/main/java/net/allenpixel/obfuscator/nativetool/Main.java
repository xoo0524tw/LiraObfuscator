package net.allenpixel.obfuscator.nativetool;
import net.allenpixel.obfuscator.nativetool.compile.Toolchain;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;
import net.allenpixel.obfuscator.nativetool.pack.BlobPacker;
import net.allenpixel.obfuscator.nativetool.rewrite.JarRewriter;
import net.allenpixel.obfuscator.vmtool.StubEmitter;
import net.allenpixel.obfuscator.vmtool.VmRewriter;
import net.allenpixel.obfuscator.nativetool.contract.ConversionReport;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import java.io.*;
/** Exact-selection compiler. VM pass runs first, then the native pass on its output. */
public final class Main {
 public static void main(String[] args) throws Exception {
  Map<String,String> opts=new LinkedHashMap<>();
  Set<String> valid=new HashSet<>(Arrays.asList("in","out","select","mapping","targets","cc","work","merge",
          "vm-select","vm-mapping","vm-annotation","vm-suggest","vm-seed","vm-no-shuffle","vm-no-fold","vm-nativeize-runtime",
          "vm-frame-mode","vm-invoke-mode","vm-field-mode","policy","report","profile","classpath"));
  for(int i=0;i<args.length;i++) {
   if(args[i].equals("--help")){String version=Main.class.getPackage().getImplementationVersion();System.out.println("Lira "+(version==null?"development":version)+" Native/VM");System.out.println("--in jar --out jar [--select methods [--mapping log]] [--targets ...] [--cc zig|path] [--work dir] [--merge artifacts]"
           + " [--vm-select methods [--vm-mapping log]] [--vm-annotation fqcn] [--vm-suggest] [--vm-no-shuffle] [--vm-no-fold] [--vm-nativeize-runtime]"
           + " [--vm-frame-mode fresh|arena] [--vm-invoke-mode legacy|typed-auto|typed-required] [--vm-field-mode legacy|typed-auto|typed-required]"
           + " [--classpath dependencies] [--policy bound-policy.json] [--profile protection-contract.json] [--report new-report.json]");return;}
   if(args[i].equals("--vm-no-shuffle")||args[i].equals("--vm-nativeize-runtime")||args[i].equals("--vm-no-fold")||args[i].equals("--vm-suggest")){if(opts.put(args[i].substring(2),"1")!=null)throw new IllegalArgumentException("Duplicate argument: "+args[i]);continue;}
   if(!args[i].startsWith("--")||!valid.contains(args[i].substring(2))||i+1==args.length)throw new IllegalArgumentException("Invalid argument: "+args[i]);
   String key=args[i].substring(2);if(opts.put(key,args[++i])!=null)throw new IllegalArgumentException("Duplicate argument: "+key);
  }
  if(opts.containsKey("vm-suggest")&&(opts.containsKey("vm-select")||opts.containsKey("vm-mapping")))
   throw new IllegalArgumentException("--vm-suggest only takes --vm-annotation; --vm-select/--vm-mapping are protect-mode flags and were ignored silently before — remove them or drop --vm-suggest");
  if(!opts.containsKey("in"))throw new IllegalArgumentException("Missing --in");
  BytecodeGuard.dependencies(opts.getOrDefault("classpath",""));
  if(opts.containsKey("vm-suggest")) {
   Path in=Paths.get(opts.get("in")).toAbsolutePath().normalize();
   VmRewriter.Result r=new VmRewriter(Collections.emptySet(),opts.get("vm-annotation"),true,0L).run(in.toString(),in.resolveSibling("suggest-unused.jar").toString());
   for(String c:r.candidates)System.out.println("[lira-vm] candidate "+c);
   System.out.println("[lira-vm] "+r.candidates.size()+" candidates");
   return;
  }
  boolean vmMode=opts.containsKey("vm-select")||opts.containsKey("vm-annotation");
  if(!vmMode&&!opts.containsKey("select"))throw new IllegalArgumentException("Missing --select or --vm-*");
  if(!opts.containsKey("out"))throw new IllegalArgumentException("Missing --out");
  if(opts.containsKey("vm-nativeize-runtime")&&(!vmMode||!opts.containsKey("select")))throw new IllegalArgumentException("--vm-nativeize-runtime requires VM mode and --select");
  StubEmitter.FrameMode frameMode=StubEmitter.FrameMode.FRESH;
  if(opts.containsKey("vm-frame-mode")) {
   if(!vmMode)throw new IllegalArgumentException("--vm-frame-mode requires VM mode");
   frameMode=StubEmitter.FrameMode.fromOption(opts.get("vm-frame-mode"));
  }
  VmRewriter.InvokeMode invokeMode=VmRewriter.InvokeMode.LEGACY;
  if(opts.containsKey("vm-invoke-mode")) {
   if(!vmMode)throw new IllegalArgumentException("--vm-invoke-mode requires VM mode");
   invokeMode=VmRewriter.InvokeMode.fromOption(opts.get("vm-invoke-mode"));
  }
  VmRewriter.FieldMode fieldMode=VmRewriter.FieldMode.LEGACY;
  if(opts.containsKey("vm-field-mode")) {
   if(!vmMode)throw new IllegalArgumentException("--vm-field-mode requires VM mode");
   fieldMode=VmRewriter.FieldMode.fromOption(opts.get("vm-field-mode"));
  }
  Path input=canonical(Paths.get(opts.get("in"))), output=canonical(Paths.get(opts.get("out")));
  if(input.equals(output)||(Files.exists(output)&&Files.isSameFile(input,output)))throw new IllegalArgumentException("Input and output must differ");
  Path workRoot=canonical(Paths.get(opts.getOrDefault("work",output+"-work")));
  if(input.startsWith(workRoot)||output.startsWith(workRoot)||workRoot.startsWith(input)||workRoot.startsWith(output))
   throw new IllegalArgumentException("Input, output and work must not alias or contain one another");
  Files.createDirectories(workRoot);Files.createDirectories(output.getParent());
  Path work=Files.createTempDirectory(workRoot,"run-");
  System.out.println("[lira-native] work "+work);
  Path reportPath=opts.containsKey("report")?canonical(Paths.get(opts.get("report"))):work.resolve("capability-report.json");
  if(Files.exists(reportPath)||reportPath.equals(input)||reportPath.equals(output))throw new IllegalArgumentException("Report must be a new path distinct from input/output");
  ConversionReport capability=new ConversionReport(input,output,reportPath);
  capability.root.put("vmFrameMode",frameMode.name().toLowerCase(Locale.ROOT));
  capability.root.put("vmInvokeModeRequested",invokeMode.label());
  capability.root.put("vmFieldModeRequested",fieldMode.label());
  Path candidate=Files.createTempFile(output.getParent(),"lira-native-",".tmp");
  try {
  if(opts.containsKey("vm-select"))capability.requestFile(Paths.get(opts.get("vm-select")),"java-vm");
  if(opts.containsKey("select"))capability.requestFile(Paths.get(opts.get("select")),"legacy-native");
  if(opts.containsKey("policy"))capability.policy(Paths.get(opts.get("policy")));
  if(opts.containsKey("profile"))capability.profile(Paths.get(opts.get("profile")));
  VmRewriter.Result vmResult=null;
  Path current=input;
  Set<String> vmInjected=Collections.emptySet();
  String vmInjectedPool=null;
  if(vmMode) {
   Selection vmSel=opts.containsKey("vm-select")?Selection.read(Paths.get(opts.get("vm-select")),opts.containsKey("vm-mapping")?Paths.get(opts.get("vm-mapping")):null):new Selection();
   capability.request(vmSel,"java-vm");
   long seed=opts.containsKey("vm-seed")?Long.parseLong(opts.get("vm-seed")):new SecureRandom().nextLong();
   Path vmOut=work.resolve("vm-stage.jar");
   VmRewriter.Result r=new VmRewriter(new LinkedHashSet<>(vmSel.resolved.values()),opts.get("vm-annotation"),false,seed,
           !opts.containsKey("vm-no-shuffle"), !opts.containsKey("vm-no-fold"), opts.containsKey("vm-nativeize-runtime"), frameMode, invokeMode, fieldMode)
           .onRejection(capability::rejection).run(current.toString(),vmOut.toString());
   vmResult=r;
   for(String s:r.skipped)System.out.println("[lira-vm] skipped "+s);
   System.out.println("[lira-vm] virtualized "+r.methodsVm+" methods (pool "+r.poolClass+", seed "+seed+", frame-mode "+frameMode+", invoke-mode "+invokeMode.label()+", field-mode "+fieldMode.label()+") -> "+vmOut);
   current=vmOut;vmInjected=r.injectedClasses;vmInjectedPool=r.poolClass;
   if(!r.invokeMode.equals(invokeMode.label()))
    throw new IllegalStateException("vm stage ran invoke-mode "+r.invokeMode+" but "+invokeMode.label()+" was requested");
   if(!r.fieldMode.equals(fieldMode.label()))
    throw new IllegalStateException("vm stage ran field-mode "+r.fieldMode+" but "+fieldMode.label()+" was requested");
  }
  if(!opts.containsKey("select")) {
   Files.copy(current,candidate,StandardCopyOption.REPLACE_EXISTING);
   validateJar(candidate);
   capability.verify(candidate,vmResult,null);
   Files.move(candidate,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   return;
  }
  Selection selection=Selection.read(Paths.get(opts.get("select")),opts.containsKey("mapping")?Paths.get(opts.get("mapping")):null);
  capability.request(selection,"legacy-native");
  List<String> targets=Arrays.asList(opts.getOrDefault("targets","windows-x64,linux-x64,macos-x64").split(","));
  if(new HashSet<>(targets).size()!=targets.size())throw new IllegalArgumentException("Duplicate targets");
  for(String t:targets)Toolchain.validateTarget(t);
  StringBuilder report=new StringBuilder();
  for(Map.Entry<String,String> e:selection.resolved.entrySet())report.append(e.getKey()).append("\t=>\t").append(e.getValue()).append('\n');
  String toolHash=hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Paths.get(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()))));
  String identity=toolHash+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(concat(Files.readAllBytes(current),report.toString().getBytes(StandardCharsets.UTF_8))));
   boolean natRt=opts.containsKey("vm-nativeize-runtime");
   JarRewriter rw=natRt
    ?new JarRewriter(selection.resolved.values(),java.util.Collections.emptySet(),vmInjected,
        java.util.Collections.singleton(vmInjectedPool),javaOnlyRuntimeClasses(vmResult,frameMode))
    :new JarRewriter(selection.resolved.values(),vmInjected);
   capability.nativeStage(rw,vmResult);
   rw.run(current.toString(),candidate.toString());
   Map<String,byte[]> extras=loaderClasses();String generated=null;Toolchain compiler=null;
   if(!opts.containsKey("merge")) {
    compiler=Toolchain.find(opts.getOrDefault("cc","auto"));if(compiler==null)throw new IllegalStateException("No C compiler found");
    int size=4;for(byte[] b:rw.conversion().codeBlobs)size+=b.length;
    byte[] stream=new byte[size];stream[0]='F';stream[1]='N';stream[2]='J';stream[3]='C';
    int pos=4;for(byte[] b:rw.conversion().codeBlobs){System.arraycopy(b,0,stream,pos,b.length);pos+=b.length;}
    byte[] key=new byte[32];new SecureRandom().nextBytes(key);
    generated=new CEmitter(rw.conversion(),rw.classRecs(),BlobPacker.packBytecode(stream,key),key).emit();
   }
   for(String target:targets) {
    Path dir=opts.containsKey("merge")?Paths.get(opts.get("merge")).resolve(target):work.resolve(target);byte[] packed;
    if(opts.containsKey("merge")) {
     String expected=Files.readString(dir.resolve("identity.txt"),StandardCharsets.UTF_8).trim();packed=Files.readAllBytes(dir.resolve("native.bin"));
     String hash=hex(MessageDigest.getInstance("SHA-256").digest(packed));
     if(!expected.equals(identity+"\n"+target+"\n"+hash))throw new IllegalArgumentException("Mismatched artifact: "+target);
    } else {
     byte[] lib=compiler.compileTarget(dir,generated,resource("jnic_interp.c"),resource("jnic_interp.h"),target);packed=BlobPacker.pack(lib);
     Files.write(dir.resolve("native.bin"),packed);Files.writeString(dir.resolve("identity.txt"),identity+"\n"+target+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(packed)),StandardCharsets.UTF_8);
    }
    extras.put("net/allenpixel/obfuscator/nativeloader/"+Toolchain.resourceFor(target),packed);System.out.println("[lira-native] packaged "+target);
   }
   JarRewriter.addToJar(candidate.toString(),extras);
   try(JarFile jar=new JarFile(candidate.toFile())){for(String key:extras.keySet())if(jar.getEntry(key)==null)throw new IllegalStateException("Missing resource: "+key);}
   Files.writeString(work.resolve("conversion-report.txt"),"input-sha256="+hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(current)))+"\n"+report,StandardCharsets.UTF_8);
   validateJar(candidate);
   capability.verify(candidate,vmResult,rw);
   Files.move(candidate,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   System.out.println("[lira-native] converted "+rw.stats().methodsConverted+" methods -> "+output);
  } catch(Exception failure) {
   try {capability.failure(failure);}catch(Exception reportFailure){failure.addSuppressed(reportFailure);}
   throw failure;
  } finally {Files.deleteIfExists(candidate);}
 }
 static Set<String> javaOnlyRuntimeClasses(VmRewriter.Result vm,StubEmitter.FrameMode frameMode) {
  Set<String> classes=new LinkedHashSet<>();
  if(frameMode==StubEmitter.FrameMode.ARENA) vm.runtimeOrigins.forEach((renamed,origin)-> {
   if(origin.equals("net/allenpixel/obfuscator/vmrt/Frames")||origin.equals("net/allenpixel/obfuscator/vmrt/FrameArena"))classes.add(renamed);
  });
  return classes;
 }
 private static Path canonical(Path path)throws IOException {
  path=path.toAbsolutePath().normalize();
  if(Files.exists(path))return path.toRealPath();
  Path parent=path.getParent();
  return parent==null?path:canonical(parent).resolve(path.getFileName());
 }
 private static void validateJar(Path path)throws IOException {
  try(JarFile jar=new JarFile(path.toFile())) {
   Enumeration<JarEntry> entries=jar.entries();byte[] buffer=new byte[8192];
   while(entries.hasMoreElements())try(InputStream in=jar.getInputStream(entries.nextElement())){while(in.read(buffer)!=-1){}}
  }
 }
 private static Map<String,byte[]> loaderClasses()throws Exception {
  Map<String,byte[]> out=new LinkedHashMap<>();File self=new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
  try(JarFile jar=new JarFile(self)){Enumeration<JarEntry> en=jar.entries();String prefix="nativetool/loader-classes/";
   while(en.hasMoreElements()){JarEntry e=en.nextElement();if(e.getName().startsWith(prefix)&&e.getName().endsWith(".class"))try(InputStream in=jar.getInputStream(e)){out.put(e.getName().substring(prefix.length()),in.readAllBytes());}}
  }
  if(!out.containsKey("net/allenpixel/obfuscator/nativeloader/NativeLoader.class")||!out.containsKey("net/allenpixel/obfuscator/nativeloader/NativeLoader$Keystream.class"))throw new IllegalStateException("Incomplete loader resources");return out;
 }
 private static byte[] resource(String n)throws IOException{try(InputStream in=Main.class.getResourceAsStream("/nativetool/"+n)){if(in==null)throw new IOException("Missing resource: "+n);return in.readAllBytes();}}
 private static byte[] concat(byte[] a,byte[] b){byte[] c=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,c,a.length,b.length);return c;}
 private static String hex(byte[] data){StringBuilder b=new StringBuilder();for(byte x:data)b.append(String.format("%02x",x&255));return b.toString();}
}
