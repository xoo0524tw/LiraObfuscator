"""Fresh isolated Minecraft launches with a test-only method-entry/exit observer."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import zipfile

ROOT=Path(__file__).resolve().parent.parent


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--matrix", required=True, type=Path)
    ap.add_argument("--snapshot", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--timeout", type=int, default=90)
    ap.add_argument("--scenarios", action="store_true", help="controlled Discord, integrated world, rotation, listener/config scenarios")
    ap.add_argument("--modes", default="plain,lira-only,lira-vm,lira-native,lira-vm-native")
    ap.add_argument("--runtime-java", type=Path, help="payload JVM; observer compiler remains JAVA_HOME")
    args=ap.parse_args()
    matrix,snapshot,out=args.matrix.resolve(),args.snapshot.resolve(),args.out.resolve()
    out.mkdir(parents=True,exist_ok=False)
    exe_suffix=".exe" if os.name=="nt" else ""
    java17=Path(os.environ["JAVA_HOME"])/"bin"/f"java{exe_suffix}"
    configured_java8=(
        args.runtime_java
        or (Path(os.environ["LIRA_JAVA8"]) if os.environ.get("LIRA_JAVA8") else None)
        or (Path(os.environ["JAVA8_HOME"])/"bin"/f"java{exe_suffix}" if os.environ.get("JAVA8_HOME") else None)
    )
    if configured_java8 is None:
        ap.error("provide --runtime-java or set LIRA_JAVA8 / JAVA8_HOME")
    java8=configured_java8.resolve()
    requested_modes=args.modes.split(",")
    allowed_modes={"plain","lira-only","lira-vm","lira-native","lira-vm-native"}
    if len(set(requested_modes)) != len(requested_modes) or not set(requested_modes) <= allowed_modes:
        ap.error("--modes must be distinct supported product modes")
    classes=out/"agent-classes";classes.mkdir()
    agent_source=ROOT/"differential/product/LaunchObserver.java"
    shutil.copy2(agent_source,out/"LaunchObserver.java")
    shutil.copy2(ROOT/"differential/product/ProductScenarios.java",out/"ProductScenarios.java")
    compile_classpath=os.pathsep.join(str(p) for p in [matrix/"inputs/tool.jar",matrix/"inputs/plain.jar",matrix/"inputs/deps/*"])
    cmd=[str(java17.parent/"javac.exe"),"--release","8","-encoding","UTF-8","-cp",compile_classpath,"-d",str(classes),str(out/"LaunchObserver.java"),str(out/"ProductScenarios.java")]
    compiled=subprocess.run(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (out/"agent-build.log").write_bytes(compiled.stdout)
    if compiled.returncode: raise SystemExit("observer compile failed")
    agent=out/"observer.jar"
    with zipfile.ZipFile(agent,"w",zipfile.ZIP_DEFLATED) as jar:
        jar.writestr("META-INF/MANIFEST.MF","Manifest-Version: 1.0\nPremain-Class: LaunchObserver\n\n")
        for p in classes.rglob("*.class"): jar.write(p,str(p.relative_to(classes)).replace("\\","/"))
        with zipfile.ZipFile(matrix/"inputs/tool.jar") as tool:
            for entry in tool.namelist():
                if entry.startswith("org/objectweb/asm/") and entry.endswith(".class"): jar.writestr(entry,tool.read(entry))
    mappings={}; scenario_mapping={}; section=None; owner=None
    for line in (matrix/"inputs/mapping.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("Class: "):
            halves=line[7:].split("=>",1)
            original=halves[0].strip().split()[-1]
            mappings[original]=halves[1].strip().split()[0] if len(halves)==2 else original
            scenario_mapping["C."+original]=mappings[original]
        elif line.strip().startswith("FieldsOf: "): section="F";owner=line.strip()[10:]
        elif line.strip().startswith("MethodsOf: "): section="M";owner=line.strip()[11:]
        elif "=>" in line and owner and section:
            left,right=line.split("=>",1);left=left.strip();right=right.strip()
            if section=="F": scenario_mapping["F."+owner+"."+left.split()[-1]]=right
            else:
                member=re.search(r"([\w$<>]+)\(([^)]*)\)",left)
                target=re.match(r"([\w$<>]+)\(",right)
                if member and target:
                    arity=len(member[2].split(",")) if member[2].strip() else 0
                    scenario_mapping["M."+owner+"."+member[1]+"."+str(arity)]=target[1]
    probe=json.loads((matrix/"start-vm-probe/capability.json").read_text())
    start_mapped=probe["methods"][0]["resolved"]
    converted=json.loads((matrix/"lira-vm/capability.json").read_text())["methods"]
    records=[]
    for mode in requested_modes:
        if mode not in {"plain","lira-only","lira-vm","lira-native","lira-vm-native"}: raise ValueError("unknown product mode")
        run=out/mode;run.mkdir(); game=run/"game";game.mkdir(); (game/"tmp").mkdir()
        artifact=matrix/mode/"product.jar"
        if not artifact.exists(): records.append(dict(mode=mode,status="no-converted-artifact"));continue
        plain=mode=="plain"
        menu="dev/tenacity/ui/mainmenu/CustomMainMenu" if plain else mappings["dev.tenacity.ui.mainmenu.CustomMainMenu"].replace(".","/")
        watches=[("dev/tenacity/bootstrap/ProtectedLaunch#start#()V" if plain else start_mapped,"ProtectedLaunch.start"),
                 (menu+"#initGui#()V","CustomMainMenu.initGui"),(menu+"#drawScreen#(IIF)V","CustomMainMenu.drawScreen"),
                 ("net/allenpixel/obfuscator/nativeloader/NativeLoader#load0#()V","NativeLoader.load0")]
        for row in converted:
            watches.append((row["requested"] if plain else row["resolved"],row["requested"].split("#")[0].split("/")[-1]+"."+row["requested"].split("#")[1]))
        if args.scenarios:
            minecraft="net.minecraft.client.Minecraft"
            tick_owner=minecraft if plain else mappings[minecraft]
            tick_name="runTick" if plain else scenario_mapping.get("M."+minecraft+".runTick.0","runTick")
            watches.append((tick_owner.replace(".","/")+"#"+tick_name+"#()V","Minecraft.runTick"))
        config=run/"observer.txt";config.write_text("".join(identity+"\t"+label+"\n" for identity,label in watches))
        scenario_config=run/"scenarios.properties"
        scenario_config.write_text("".join(key+"="+value+"\n" for key,value in ({} if plain else scenario_mapping).items()),encoding="ascii")
        cmd=[str(java8),"-Xms256m","-Xmx1024m","-XX:+UseSerialGC","-Dfile.encoding=UTF-8",
             "-Djava.io.tmpdir="+str(game/"tmp"),"-Djava.library.path="+str(snapshot/"source/natives"),
             "-javaagent:"+str(agent)+"="+str(config),"-cp",str(artifact)+os.pathsep+str(matrix/"inputs/deps/*"),
             "net.minecraft.client.main.Main","--version","mcp","--accessToken","0","--username","P0P1Smoke",
             "--uuid","00000000000000000000000000000000","--assetsDir",str(snapshot/"source/src/main/resources/assets"),
             "--assetIndex","1.8","--userProperties","{}","--gameDir",str(game),"--width","640","--height","360"]
        if args.scenarios: cmd.insert(1,"-Dp0p1.scenarios="+str(scenario_config))
        log=run/"launch.log"; started=time.perf_counter(); terminated=False; observed=False
        with log.open("wb") as sink:
            proc=subprocess.Popen(cmd,cwd=game,stdout=sink,stderr=subprocess.STDOUT,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
            while proc.poll() is None and time.perf_counter()-started < args.timeout:
                # Read process output without interacting with user windows.
                current=log.read_text(encoding="utf-8",errors="replace")
                if "P0P1_SCENARIO FAILED" in current: break
                if ("P0P1_SCENARIO PASS ALL" if args.scenarios else "EXIT CustomMainMenu.drawScreen") in current:
                    observed=True;break
                time.sleep(0.2)
            if proc.poll() is None: proc.terminate();terminated=True
            try: proc.wait(timeout=15)
            except subprocess.TimeoutExpired: proc.kill();proc.wait(timeout=15)
        text=log.read_text(encoding="utf-8",errors="replace")
        linkage_errors=sorted(set(re.findall(r"\b(?:NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|IllegalAccessError|UnsatisfiedLinkError|VerifyError|ExceptionInInitializerError)\b",text)))
        crashes=[str(p.relative_to(run)) for p in (game/"crash-reports").glob("*") if p.is_file()]
        observed=observed and not linkage_errors and not crashes
        events=[dict(nano=int(n),event=e) for n,e in re.findall(r"P0P1_OBSERVER (\d+) ([^\r\n]+)",text)]
        passed_status="product-scenarios-passed" if args.scenarios else "menu-draw-return-observed"
        records.append(dict(mode=mode,status=passed_status if observed else "scenario-failed" if "P0P1_SCENARIO FAILED" in text else "exited-before-menu" if not terminated else "timeout-before-menu",
                            command=cmd,exitCode=proc.returncode,terminatedByHarness=terminated,processSeconds=time.perf_counter()-started,
                            artifactSha256=hashlib.sha256(artifact.read_bytes()).hexdigest(),events=events,
                            cacheControl="fresh JVM/gameDir; OS caches uncontrolled", observer="entry/exit instrumentation; exploratory cost, not uninstrumented latency",
                            scenarioResults=re.findall(r"P0P1_SCENARIO PASS ([^\r\n]+)",text),
                            linkageErrors=linkage_errors,crashReports=crashes,
                            visualRendering="framebuffer-exported-for-review" if args.scenarios else "pending-manual",
                            worldAndRotation="automated-integrated-world" if observed and args.scenarios else "pending-manual",
                            discordPositiveBranch="controlled-HTTPS-PNG" if observed and args.scenarios else "not-covered"))
        (out/"report.json").write_text(json.dumps(dict(schema="tenacity-launch-smoke/1",observerSha256=hashlib.sha256(agent.read_bytes()).hexdigest(),records=records),indent=2)+"\n")
        print(mode,records[-1]["status"],flush=True)
    return 0 if records and all(r["status"]==("product-scenarios-passed" if args.scenarios else "menu-draw-return-observed") for r in records) else 1


if __name__=="__main__": raise SystemExit(main())
