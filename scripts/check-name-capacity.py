"""Build valid release-8 classes directly in a JAR, beyond Windows filename/JNI name buffers."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import shutil
import struct
import zipfile

spec=importlib.util.spec_from_file_location("differential",Path(__file__).with_name("differential-check.py"))
d=importlib.util.module_from_spec(spec);spec.loader.exec_module(d)

def clazz(owner,value,allocate=None):
    def u2(n):return struct.pack(">H",n)
    def utf(s):b=s.encode("utf-8");return b"\1"+u2(len(b))+b
    cp=utf(owner)+b"\7"+u2(1)+utf("java/lang/Object")+b"\7"+u2(3)+utf("m")+utf("()I")+utf("Code")
    if allocate:cp+=utf(allocate)+b"\7"+u2(8)
    body=(bytes([0xbb,0,9,0x57]) if allocate else b"")+bytes([0x10,value,0xac])
    code=u2(1)+u2(0)+struct.pack(">I",len(body))+body+u2(0)+u2(0)
    return bytes.fromhex("cafebabe00000034")+u2(10 if allocate else 8)+cp+u2(0x21)+u2(2)+u2(4)+u2(0)+u2(0)+u2(1)+u2(9)+u2(5)+u2(6)+u2(1)+u2(7)+struct.pack(">I",len(code))+code+u2(0)

def interface_class(owner):
    def u2(n):return struct.pack(">H",n)
    def utf(s):b=s.encode("utf-8");return b"\1"+u2(len(b))+b
    cp=utf(owner)+b"\7"+u2(1)+utf("java/lang/Object")+b"\7"+u2(3)
    return bytes.fromhex("cafebabe00000034")+u2(5)+cp+u2(0x601)+u2(2)+u2(4)+u2(0)*4

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--out",type=Path,required=True)
    ap.add_argument("--modes",default="vm,native,vm-native");ap.add_argument("--java8",type=Path,default=os.environ.get("FACET_TEST_JAVA8"))
    a=ap.parse_args();out=a.out.resolve();out.mkdir(parents=True,exist_ok=False)
    inputs=out/"inputs";inputs.mkdir();classes=out/"classes";classes.mkdir()
    shutil.copy2(d.TOOL_JAR,inputs/"tool.jar");d.TOOL_JAR=inputs/"tool.jar"
    for script in (Path(__file__),Path(__file__).with_name("classfile_inspect.py"),Path(__file__).with_name("differential-check.py")):
        shutil.copy2(script,inputs/script.name)
    owners=["diff/Long"+"N"*1030,"diff/Wide"+"W"*1400]
    source=inputs/"NameCapacity.java"
    source.write_text('public class NameCapacity { public static void main(String[] args) throws Exception { System.out.println('
        +' + ":" + '.join('Class.forName("'+owner.replace("/",".")+'").getMethod("m").invoke(null)' for owner in owners)
        +'); try { Class.forName("diff.InterfaceAllocation").getMethod("m").invoke(null); throw new AssertionError("interface new accepted"); } '
        +'catch(java.lang.reflect.InvocationTargetException e) { System.out.println("allocation="+e.getCause().getClass().getName()); } } }',encoding="utf-8")
    code,text,timeout=d.run([str(d.javac_exe()),"--release","8","-encoding","UTF-8","-d",str(classes),str(source)],out,60)
    d.write_output(out/"javac.log",text);assert code==0 and not timeout
    plain=inputs/"plain.jar"
    with zipfile.ZipFile(plain,"w",zipfile.ZIP_DEFLATED) as jar:
        jar.writestr("META-INF/MANIFEST.MF","Manifest-Version: 1.0\nMain-Class: NameCapacity\n\n")
        jar.write(classes/"NameCapacity.class","NameCapacity.class")
        for owner,value in zip(owners,(7,11)):jar.writestr(owner+".class",clazz(owner,value))
        jar.writestr("diff/AllocationInterface.class",interface_class("diff/AllocationInterface"))
        jar.writestr("diff/InterfaceAllocation.class",clazz("diff/InterfaceAllocation",7,"diff/AllocationInterface"))
    selection=inputs/"select.txt";identities=[owner+"#m#()I" for owner in owners]
    identities.append("diff/InterfaceAllocation#m#()I")
    selection.write_text("\n".join(identities)+"\n",encoding="utf-8")
    runtimes=[str(d.java_exe())]+([str(a.java8)] if a.java8 else []);records=[]
    for mode in ("plain",)+tuple(a.modes.split(",")):
        run=out/mode;run.mkdir();artifact=plain if mode=="plain" else run/"variant.jar"
        if mode!="plain":
            passed,error,cmd=d.convert(mode,plain,artifact,run/"work",selection,20261012,run/"convert.log",selection)
            assert passed is True,error
            receipt=next((run/"work").glob("run-*/capability-report.json"))
            if mode!="native":assert not d.verify_receipt(artifact,receipt,"java-vm",identities)
            if mode!="vm":
                stage=next((run/"work").glob("run-*/vm-stage.jar")) if mode=="vm-native" else plain
                assert not d.verify_receipt(artifact,receipt,"legacy-native",identities,native_input=stage)
        for i,java in enumerate(runtimes):
            cwd=run/str(i);cwd.mkdir()
            code,text,timeout=d.run_jar(artifact,"NameCapacity",[],[],cwd,120,cwd/"raw.log",java)
            passed=code==0 and not timeout and text.splitlines()==["7:11","allocation=java.lang.InstantiationError"]
            records.append(dict(mode=mode,java=java,status="passed" if passed else "failed",artifactSha256=d.sha256(artifact)))
            (out/"report.json").write_text(json.dumps(dict(schema="native-name-capacity/1",classNamesUtf8Bytes=[len(n.encode("utf-8")) for n in owners],
                toolSha256=d.sha256(d.TOOL_JAR),records=records,inputs={p.name:d.sha256(p) for p in inputs.iterdir() if p.is_file()}),indent=2)+"\n",encoding="utf-8")
            print(mode,i,records[-1]["status"],flush=True)
    return 0 if all(r["status"]=="passed" for r in records) else 1

if __name__=="__main__":raise SystemExit(main())
