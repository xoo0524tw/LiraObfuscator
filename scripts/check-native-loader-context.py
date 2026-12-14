"""Native libraries have one defining-loader context; mixed-owner registration must fail closed."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import shutil

spec=importlib.util.spec_from_file_location("differential",Path(__file__).with_name("differential-check.py"))
d=importlib.util.module_from_spec(spec);spec.loader.exec_module(d)

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--matrix",type=Path,required=True);ap.add_argument("--out",type=Path,required=True)
    ap.add_argument("--java8",type=Path,default=os.environ.get("LIRA_TEST_JAVA8"));ap.add_argument("--tool-jar",type=Path);a=ap.parse_args()
    # The standard task uses its frozen matrix tool; replay can provide a newly built tool.
    matrix=a.matrix.resolve();out=a.out.resolve();out.mkdir(parents=True,exist_ok=False)
    inputs=out/"inputs";inputs.mkdir();classes=out/"classes";classes.mkdir()
    for name,source in (("plain.jar",matrix/"shared-runtime-loaders/plain.jar"),("tool.jar",a.tool_jar or matrix/"inputs/lira-native.jar")):
        shutil.copy2(source,inputs/name)
    for source in (Path(__file__),Path(__file__).with_name("differential-check.py"),Path(__file__).with_name("classfile_inspect.py")):shutil.copy2(source,inputs/source.name)
    d.TOOL_JAR=inputs/"tool.jar";selection=inputs/"select.txt"
    identity="diff/SharedRuntimeLoaders$Payload#read#()I";selection.write_text(identity+"\n",encoding="utf-8")
    artifact=out/"native.jar";work=out/"work";work.mkdir()
    passed,error,cmd=d.convert("native",inputs/"plain.jar",artifact,work,selection,20261012,out/"convert.log",selection)
    assert passed is True,error
    receipt=next(work.glob("run-*/capability-report.json"));assert not d.verify_receipt(artifact,receipt,"legacy-native",[identity],native_input=inputs/"plain.jar")
    receipt_data=json.loads(receipt.read_text(encoding="utf-8"))
    assert receipt_data["nativeLoaderContext"]=="single-artifact-and-loader/registration-checked"
    loader_cls=receipt_data.get("nativeLoaderClass","net/allenpixel/obfuscator/nativeloader/NativeLoader").replace("/",".")
    reg_method=receipt_data.get("nativeLoaderMethods",{}).get("registerNatives0","registerNatives0")
    source=inputs/"ParentProbe.java";source.write_text(f'public class ParentProbe {{ public static void main(String[] a) throws Exception {{ if(a.length>0) Class.forName("{loader_cls}").getMethod("{reg_method}",Class.class).invoke(null,ParentProbe.class); else System.out.println(Class.forName("diff.SharedRuntimeLoaders$Payload").getMethod("read").invoke(null)); }} }}',encoding="utf-8")
    code,text,timeout=d.run([str(d.javac_exe()),"--release","8","-d",str(classes),str(source)],out,60)
    d.write_output(out/"javac.log",text);assert code==0 and not timeout
    rows=[]
    for i,java in enumerate([str(d.java_exe())]+([str(a.java8)] if a.java8 else [])):
        for case in ("same-loader","mixed-loader","mixed-artifact"):
            cwd=out/(str(i)+"-"+case);cwd.mkdir()
            if case!="mixed-loader":
                code,text,timeout=d.run([java,"-cp",str(classes)+os.pathsep+str(artifact),"ParentProbe"]+(["artifact"] if case=="mixed-artifact" else []),cwd,120)
                d.write_output(cwd/"raw.log",text)
                passed=not timeout and ((code==0 and text.strip()=="1") if case=="same-loader" else code!=0 and "NATIVE_ARTIFACT_CONTEXT_MISMATCH" in text)
            else:
                code,text,timeout=d.run_jar(artifact,"diff.SharedRuntimeLoaders",[],[],cwd,120,cwd/"raw.log",java)
                passed=code!=0 and not timeout and "NATIVE_LOADER_CONTEXT_MISMATCH" in text and "a=1" not in text and "b=1" not in text
            rows.append(dict(case=case,java=java,status="passed" if passed else "failed",exitCode=code,
                             phase="registration" if case!="same-loader" else "execution"))
            print(case,i,rows[-1]["status"],flush=True)
    (out/"report.json").write_text(json.dumps(dict(schema="native-loader-context/1",rows=rows,command=cmd,toolSha256=d.sha256(d.TOOL_JAR),artifactSha256=d.sha256(artifact)),indent=2)+"\n",encoding="utf-8")
    return 0 if all(r["status"]=="passed" for r in rows) else 1

if __name__=="__main__":raise SystemExit(main())
