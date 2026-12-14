package net.allenpixel.obfuscator.nativetool;
import net.allenpixel.obfuscator.nativetool.compile.NativeOptProfile;
import net.allenpixel.obfuscator.nativetool.compile.Toolchain;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;
import net.allenpixel.obfuscator.nativetool.pack.BlobPacker;
import net.allenpixel.obfuscator.nativetool.pack.BuildSeed;
import net.allenpixel.obfuscator.nativetool.rewrite.JarRewriter;
import net.allenpixel.obfuscator.nativetool.rewrite.NativeLoaderRenamer;
import net.allenpixel.obfuscator.vmtool.StubEmitter;
import net.allenpixel.obfuscator.vmtool.VmRewriter;
import net.allenpixel.obfuscator.nativeaot.DirectNativeMode;
import net.allenpixel.obfuscator.nativevm.NativeVmSerializer;
import net.allenpixel.obfuscator.nativetool.contract.ConversionReport;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import java.io.*;
/** Shared exact-selection pipeline. Calls serialize the verifier's process-wide dependency state. */
public final class ProtectionProcessor {
 private ProtectionProcessor() {}
 public static synchronized ProtectionResult process(ProtectionRequest request) throws Exception {
  Map<String,String> opts=Objects.requireNonNull(request, "request").options();
  if(opts.containsKey("vm-suggest")&&(opts.containsKey("vm-select")||opts.containsKey("vm-mapping")))
   throw new IllegalArgumentException("--vm-suggest only takes --vm-annotation; --vm-select/--vm-mapping are protect-mode flags and were ignored silently before — remove them or drop --vm-suggest");
  if(!opts.containsKey("in"))throw new IllegalArgumentException("Missing --in");
  BytecodeGuard.dependencies(opts.getOrDefault("classpath",""));
  if(opts.containsKey("vm-suggest")) {
   Path in=Paths.get(opts.get("in")).toAbsolutePath().normalize();
   VmRewriter.Result r=new VmRewriter(Collections.emptySet(),opts.get("vm-annotation"),true,0L).run(in.toString(),in.resolveSibling("suggest-unused.jar").toString());
   for(String c:r.candidates)System.out.println("[lira-vm] candidate "+c);
   System.out.println("[lira-vm] "+r.candidates.size()+" candidates");
   return new ProtectionResult(null, null, null, r.candidates);
  }
  boolean vmMode=opts.containsKey("vm-select")||opts.containsKey("vm-annotation");
  boolean hasNativeSelect=opts.containsKey("select")||opts.containsKey("native-vm-select");
  if(!vmMode&&!hasNativeSelect)throw new IllegalArgumentException("Missing --select, --native-vm-select or --vm-*");
  if(!opts.containsKey("out"))throw new IllegalArgumentException("Missing --out");
  if(opts.containsKey("vm-nativeize-runtime")&&(!vmMode||!hasNativeSelect))throw new IllegalArgumentException("--vm-nativeize-runtime requires VM mode and --select");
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
  DirectNativeMode nativeMode=DirectNativeMode.LEGACY;
  if(opts.containsKey("native-mode")) {
   if(!hasNativeSelect)throw new IllegalArgumentException("--native-mode requires --select or --native-vm-select");
   nativeMode=DirectNativeMode.fromOption(opts.get("native-mode"));
   if(!opts.containsKey("select")&&!opts.containsKey("vm-nativeize-runtime")
           &&nativeMode!=DirectNativeMode.LEGACY&&!nativeMode.isNativeVm())
    throw new IllegalArgumentException("--native-mode "+nativeMode.label()+" requires --select or --vm-nativeize-runtime when used with --native-vm-select");
  }
  NativeOptProfile optProfile=NativeOptProfile.BALANCED;
  if(opts.containsKey("native-opt-profile")) {
   if(!hasNativeSelect)throw new IllegalArgumentException("--native-opt-profile requires --select or --native-vm-select");
   optProfile=NativeOptProfile.fromOption(opts.get("native-opt-profile"));
  }
  Long envelopeSeed=null;
  if(opts.containsKey("native-envelope-seed")) {
   if(!hasNativeSelect)throw new IllegalArgumentException("--native-envelope-seed requires --select or --native-vm-select");
   envelopeSeed=net.allenpixel.obfuscator.core.config.CoreHardeningConfig.parseSeed(opts.get("native-envelope-seed"));
  }
  boolean coupleEnvelope=vmMode&&hasNativeSelect;
  if(coupleEnvelope&&opts.containsKey("merge")) {
   if(envelopeSeed==null)
    throw new IllegalArgumentException("--merge with both VM and native requires --native-envelope-seed from the original build");
   if(!opts.containsKey("vm-seed"))
    throw new IllegalArgumentException("--merge with both VM and native requires --vm-seed from the original build");
  }
  Long explicitNativeSeed=null;
  if(opts.containsKey("native-seed")) {
   if(!hasNativeSelect)throw new IllegalArgumentException("--native-seed requires --select or --native-vm-select");
   explicitNativeSeed=net.allenpixel.obfuscator.core.config.CoreHardeningConfig.parseSeed(opts.get("native-seed"));
  }
  Path nativeCacheDir=null;
  if(opts.containsKey("native-cache-dir")) {
   if(!hasNativeSelect)throw new IllegalArgumentException("--native-cache-dir requires --select or --native-vm-select");
   String rawCache=opts.get("native-cache-dir");
   if(rawCache==null||rawCache.trim().isEmpty())throw new IllegalArgumentException("--native-cache-dir must not be blank");
   nativeCacheDir=canonical(Paths.get(rawCache.trim()));
   if(Files.exists(nativeCacheDir)&&!Files.isDirectory(nativeCacheDir))
    throw new IllegalArgumentException("--native-cache-dir must be a directory: "+nativeCacheDir);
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
  capability.root.put("nativeModeRequested",nativeMode.label());
  capability.root.put("nativeOptProfile",optProfile.label());
  Path candidate=Files.createTempFile(output.getParent(),"lira-native-",".tmp");
  try {
  if(opts.containsKey("vm-select"))capability.requestFile(Paths.get(opts.get("vm-select")),"java-vm");
  String nativeReqBackend = nativeMode == DirectNativeMode.DIRECT_REQUIRED ? "direct-native"
          : (nativeMode == DirectNativeMode.NATIVE_VM_REQUIRED ? "native-vm" : "legacy-native");
  if(opts.containsKey("select"))capability.requestFile(Paths.get(opts.get("select")),nativeReqBackend);
  if(opts.containsKey("native-vm-select"))capability.requestFile(Paths.get(opts.get("native-vm-select")),"native-vm");
  if(opts.containsKey("policy"))capability.policy(Paths.get(opts.get("policy")));
  if(opts.containsKey("profile"))capability.profile(Paths.get(opts.get("profile")));
  byte[] buildSeed=BuildSeed.generate();
  SecureRandom buildRng=new SecureRandom();
  int codeMask;
  int strMask;
  int nvmMask;
  if(envelopeSeed!=null) {
   int[] masks=CEmitter.deriveEnvelopeMasks(envelopeSeed);
   codeMask=masks[0];
   strMask=masks[1];
   nvmMask=masks[2];
  } else {
   codeMask=buildRng.nextInt();
   strMask=buildRng.nextInt();
   nvmMask=buildRng.nextInt();
  }
  long expectedEnvelope=CEmitter.expectedIntegrityToken(codeMask,strMask,nvmMask);
  capability.root.put("crossLayerEnvelopeCoupled",coupleEnvelope);
  capability.root.put("nativeEnvelopeSeedSupplied",envelopeSeed!=null);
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
           .coupleNativeEnvelope(coupleEnvelope, expectedEnvelope)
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
  if(!hasNativeSelect) {
   Files.copy(current,candidate,StandardCopyOption.REPLACE_EXISTING);
   validateJar(candidate);
   capability.verify(candidate,vmResult,null);
   Files.move(candidate,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   return new ProtectionResult(output, reportPath, work, List.of());
  }
  Path mappingPath=opts.containsKey("mapping")?Paths.get(opts.get("mapping")):null;
  Selection selection=opts.containsKey("select")?Selection.read(Paths.get(opts.get("select")),mappingPath):new Selection();
  if(opts.containsKey("select"))capability.request(selection,nativeReqBackend);
  Selection nvmSelection=opts.containsKey("native-vm-select")?Selection.read(Paths.get(opts.get("native-vm-select")),mappingPath):new Selection();
  if(opts.containsKey("native-vm-select"))capability.request(nvmSelection,"native-vm");
  for(String id:nvmSelection.resolved.values()){
   if(selection.resolved.containsValue(id))throw new CapabilityRejected("selection","native",id,"SELECTION_CONFLICT","Method selected in both --select and --native-vm-select: "+id);
  }
  List<String> targets=Arrays.asList(opts.getOrDefault("targets","windows-x64,linux-x64,macos-x64").split(","));
  if(new HashSet<>(targets).size()!=targets.size())throw new IllegalArgumentException("Duplicate targets");
  for(String t:targets)Toolchain.validateTarget(t);
  boolean natRt=opts.containsKey("vm-nativeize-runtime");
  long nativeSeed=explicitNativeSeed!=null?explicitNativeSeed:new SecureRandom().nextLong();
  StringBuilder report=new StringBuilder();
  StringBuilder idSel=new StringBuilder();
  idSel.append("[select]\n");
  for(Map.Entry<String,String> e:selection.resolved.entrySet()){
   report.append(e.getKey()).append("\t=>\t").append(e.getValue()).append('\n');
   idSel.append(e.getKey()).append("\t=>\t").append(e.getValue()).append('\n');
  }
  idSel.append("[native-vm-select]\n");
  for(Map.Entry<String,String> e:nvmSelection.resolved.entrySet()){
   report.append(e.getKey()).append("\t=>\t").append(e.getValue()).append('\n');
   idSel.append(e.getKey()).append("\t=>\t").append(e.getValue()).append('\n');
  }
  String envTag=envelopeSeed!=null?hex(MessageDigest.getInstance("SHA-256").digest(("env:"+envelopeSeed).getBytes(StandardCharsets.UTF_8))):"no-env";
  String seedTag=explicitNativeSeed!=null?hex(MessageDigest.getInstance("SHA-256").digest(("seed:"+explicitNativeSeed).getBytes(StandardCharsets.UTF_8))):"unseeded";
  String idMeta="mode="+nativeMode.label()+"\nprofile="+optProfile.label()+"\nnatRt="+natRt
          +"\ncoupleEnvelope="+coupleEnvelope+"\nenv="+envTag+"\nseed="+seedTag+"\n";
  String toolHash=hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Paths.get(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()))));
  String identity=toolHash+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(concat(canonicalJarDigest(current),(idMeta+idSel).getBytes(StandardCharsets.UTF_8))));
   NativeLoaderRenamer loaderRenamer = new NativeLoaderRenamer(nativeSeed);
   JarRewriter rw=(natRt
    ?new JarRewriter(selection.resolved.values(),java.util.Collections.emptySet(),vmInjected,
        java.util.Collections.singleton(vmInjectedPool),javaOnlyRuntimeClasses(vmResult,frameMode),nativeMode,nativeSeed)
    :new JarRewriter(selection.resolved.values(),vmInjected,java.util.Collections.emptySet(),
        java.util.Collections.emptySet(),java.util.Collections.emptySet(),nativeMode,nativeSeed))
    .withNativeVmSelected(nvmSelection.resolved.values())
    .withLoaderRenamer(loaderRenamer);
   capability.nativeStage(rw,vmResult);
   rw.run(current.toString(),candidate.toString());
   Map<String,byte[]> rawLoaders=loaderClasses();
   Map<String,byte[]> extras=new LinkedHashMap<>();
   for(Map.Entry<String,byte[]> le:rawLoaders.entrySet()) {
    extras.put(loaderRenamer.renameEntryName(le.getKey()), loaderRenamer.renameLoaderClass(le.getValue()));
   }
   String generated=null;Toolchain compiler=null;
   if(!opts.containsKey("merge")) {
    compiler=Toolchain.find(opts.getOrDefault("cc","auto"));if(compiler==null)throw new IllegalStateException("No C compiler found");
    int size=4;for(byte[] b:rw.conversion().codeBlobs)size+=b.length;
    byte[] stream=new byte[size];stream[0]='F';stream[1]='N';stream[2]='J';stream[3]='C';
    int pos=4;for(byte[] b:rw.conversion().codeBlobs){System.arraycopy(b,0,stream,pos,b.length);pos+=b.length;}
    byte[] codeKey=BuildSeed.deriveKey(buildSeed,"lira-native-bytecode-v2");
    byte[] codeNonce=new byte[12];buildRng.nextBytes(codeNonce);
    BlobPacker.SealedBlob codeSealed=BlobPacker.packBytecode(stream,rw.conversion().methodDefs.size(),codeKey,codeNonce);

    byte[] strKey=BuildSeed.deriveKey(buildSeed,"lira-native-strings-v2");
    byte[] strNonce=new byte[12];buildRng.nextBytes(strNonce);
    BlobPacker.SealedBlob strSealed=BlobPacker.packStrings(rw.conversion().str.strings,strKey,strNonce);

    BlobPacker.SealedBlob nvmSealed=null;
    byte[] nvmKeyMasked=new byte[32];
    byte[] nvmNonce=new byte[12];
    int nvmCount=rw.nativeVmPrograms().size();
    if(nvmCount>0) {
     byte[] plainNvm=NativeVmSerializer.serialize(rw.nativeVmPrograms(),nativeSeed);
     byte[] nvmKey=BuildSeed.deriveKey(buildSeed,"lira-native-vm-v1");
     buildRng.nextBytes(nvmNonce);
     nvmSealed=NativeVmSerializer.pack(plainNvm,nvmCount,nvmKey,nvmNonce);
     nvmKeyMasked=BlobPacker.maskKey(nvmKey,nvmMask);
    }

    generated=new CEmitter(rw.conversion(),rw.classRecs(),
            codeSealed,BlobPacker.maskKey(codeKey,codeMask),codeMask,codeNonce,
            strSealed,BlobPacker.maskKey(strKey,strMask),strMask,strNonce,
            rw.directFunctions(),
            nvmCount,nvmSealed,nvmKeyMasked,nvmMask,nvmNonce,loaderRenamer).emit();
   }
   Map<String,String> nativeResourceMap=new LinkedHashMap<>();
   for(String target:targets) {
    Path dir=opts.containsKey("merge")?Paths.get(opts.get("merge")).resolve(target):work.resolve(target);byte[] packed;
    String bootRes=Toolchain.reflectResourceFor(target);
    byte[] bootPacked=null;
    if(opts.containsKey("merge")) {
     String expected=Files.readString(dir.resolve("identity.txt"),StandardCharsets.UTF_8).trim();
     packed=Files.readAllBytes(dir.resolve("native.bin"));
     String actualLine=identity+"\n"+target+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(packed));
     if(bootRes!=null) {
      Path bootPath=dir.resolve("reflect.bin");
      if(!Files.exists(bootPath))throw new IllegalArgumentException("Missing reflective bootstrap artifact: "+target);
      bootPacked=Files.readAllBytes(bootPath);
      actualLine+="\nreflect:"+hex(MessageDigest.getInstance("SHA-256").digest(bootPacked));
     }
     if(!expected.equals(actualLine))throw new IllegalArgumentException("Mismatched artifact: "+target);
    } else {
     byte[] lib=compiler.compileTarget(dir,generated,resource("jnic_interp.c"),resource("jnic_interp.h"),target,optProfile,nativeCacheDir);
     packed=BlobPacker.pack(lib);
     Files.write(dir.resolve("native.bin"),packed);
     String idLine=identity+"\n"+target+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(packed));
     if(bootRes!=null) {
      byte[] bootDll=compiler.compileReflectBootstrap(dir,resource("lira_reflect.c"),nativeCacheDir,loaderRenamer);
      bootPacked=BlobPacker.pack(bootDll);
      Files.write(dir.resolve("reflect.bin"),bootPacked);
      idLine+="\nreflect:"+hex(MessageDigest.getInstance("SHA-256").digest(bootPacked));
     }
     Files.writeString(dir.resolve("identity.txt"),idLine,StandardCharsets.UTF_8);
    }
    String resPath=loaderRenamer.resourcePathFor(target);
    extras.put(resPath,packed);
    nativeResourceMap.put(target,resPath);
    if(bootRes!=null&&bootPacked!=null) {
     String bootPath=loaderRenamer.reflectResourcePathFor(target);
     extras.put(bootPath,bootPacked);
     nativeResourceMap.put(target+"-boot",bootPath);
    }
    System.out.println("[lira-native] packaged "+target);
   }
   capability.root.put("nativeLoaderPackage",loaderRenamer.pkg);
   capability.root.put("nativeLoaderClass",loaderRenamer.loaderClass);
   capability.root.put("nativeLoaderMethods",loaderRenamer.methodReceiptMap());
   capability.root.put("nativeResources",nativeResourceMap);
   JarRewriter.addToJar(candidate.toString(),extras);
   try(JarFile jar=new JarFile(candidate.toFile())){for(String key:extras.keySet())if(jar.getEntry(key)==null)throw new IllegalStateException("Missing resource: "+key);}
   Files.writeString(work.resolve("conversion-report.txt"),"input-sha256="+hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(current)))+"\n"+report,StandardCharsets.UTF_8);
   validateJar(candidate);
   capability.verify(candidate,vmResult,rw);
   Files.move(candidate,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   System.out.println("[lira-native] converted "+rw.stats().methodsConverted+" methods (mode "+nativeMode.label()+", direct "+rw.directMethods().size()+", native-vm "+rw.nativeVmMethods().size()+") -> "+output);
   return new ProtectionResult(output, reportPath, work, List.of());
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
  Map<String,byte[]> out=new LinkedHashMap<>();File self=new File(ProtectionProcessor.class.getProtectionDomain().getCodeSource().getLocation().toURI());
  try(JarFile jar=new JarFile(self)){Enumeration<JarEntry> en=jar.entries();String prefix="nativetool/loader-classes/";
   while(en.hasMoreElements()){JarEntry e=en.nextElement();if(e.getName().startsWith(prefix)&&e.getName().endsWith(".class"))try(InputStream in=jar.getInputStream(e)){out.put(e.getName().substring(prefix.length()),in.readAllBytes());}}
  }
  String loader="net/allenpixel/obfuscator/nativeloader/NativeLoader";
  List<String> missing=List.of(loader+".class",loader+"$ChaCha20.class").stream()
          .filter(name->!out.containsKey(name)).toList();
  if(!missing.isEmpty())throw new IllegalStateException("Missing loader resources: "+missing);
  return out;
 }
 private static byte[] resource(String n)throws IOException{try(InputStream in=ProtectionProcessor.class.getResourceAsStream("/nativetool/"+n)){if(in==null)throw new IOException("Missing resource: "+n);return in.readAllBytes();}}
 private static byte[] canonicalJarDigest(Path jarPath)throws Exception {
  MessageDigest md=MessageDigest.getInstance("SHA-256");
  TreeMap<String,byte[]> entries=new TreeMap<>();
  try(JarFile jar=new JarFile(jarPath.toFile())) {
   Enumeration<JarEntry> en=jar.entries();
   while(en.hasMoreElements()) {
    JarEntry e=en.nextElement();
    if(e.isDirectory())continue;
    try(InputStream in=jar.getInputStream(e)) { entries.put(e.getName(),in.readAllBytes()); }
   }
  }
  for(Map.Entry<String,byte[]> e:entries.entrySet()) {
   byte[] name=e.getKey().getBytes(StandardCharsets.UTF_8);
   byte[] data=e.getValue();
   md.update((byte)(name.length>>>24));md.update((byte)(name.length>>>16));
   md.update((byte)(name.length>>>8));md.update((byte)name.length);
   md.update(name);
   md.update((byte)(data.length>>>24));md.update((byte)(data.length>>>16));
   md.update((byte)(data.length>>>8));md.update((byte)data.length);
   md.update(data);
  }
  return md.digest();
 }
 private static byte[] concat(byte[] a,byte[] b){byte[] c=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,c,a.length,b.length);return c;}
 private static String hex(byte[] data){StringBuilder b=new StringBuilder();for(byte x:data)b.append(String.format("%02x",x&255));return b.toString();}
}
