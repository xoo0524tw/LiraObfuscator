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
    args=ap.parse_args()
    matrix,snapshot,out=args.matrix.resolve(),args.snapshot.resolve(),args.out.resolve()
    out.mkdir(parents=True,exist_ok=False)
    java17=Path(os.environ["JAVA_HOME"])/"bin/java.exe"
    java8=Path("C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe")
    classes=out/"agent-classes";classes.mkdir()
    agent_source=ROOT/"differential/product/LaunchObserver.java"
    shutil.copy2(agent_source,out/"LaunchObserver.java")
    cmd=[str(java17.parent/"javac.exe"),"--release","8","-encoding","UTF-8","-cp",str(matrix/"inputs/tool.jar"),"-d",str(classes),str(out/"LaunchObserver.java")]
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
    mappings={}
    for line in (matrix/"inputs/mapping.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("Class: "):
            halves=line[7:].split("=>",1)
            original=halves[0].strip().split()[-1]
            mappings[original]=halves[1].strip().split()[0] if len(halves)==2 else original
    probe=json.loads((matrix/"start-vm-probe/capability.json").read_text())
    start_mapped=probe["methods"][0]["resolved"]
    converted=json.loads((matrix/"facet-vm/capability.json").read_text())["methods"]
    records=[]
    for mode in ["plain","facet-only","facet-vm","facet-native","facet-vm-native"]:
        run=out/mode;run.mkdir(); game=run/"game";game.mkdir(); (game/"tmp").mkdir()
        artifact=matrix/mode/"product.jar"
        if not artifact.exists(): records.append(dict(mode=mode,status="no-converted-artifact"));continue
        plain=mode=="plain"
        menu="dev/tenacity/ui/mainmenu/CustomMainMenu" if plain else mappings["dev.tenacity.ui.mainmenu.CustomMainMenu"].replace(".","/")
        watches=[("dev/tenacity/bootstrap/ProtectedLaunch#start#()V" if plain else start_mapped,"ProtectedLaunch.start"),
                 (menu+"#initGui#()V","CustomMainMenu.initGui"),(menu+"#drawScreen#(IIF)V","CustomMainMenu.drawScreen"),
                 ("net/allenpixel/nativeloader/NativeLoader#load0#()V","NativeLoader.load0")]
        for row in converted:
            watches.append((row["requested"] if plain else row["resolved"],row["requested"].split("#")[0].split("/")[-1]+"."+row["requested"].split("#")[1]))
        config=run/"observer.txt";config.write_text("".join(identity+"\t"+label+"\n" for identity,label in watches))
        cmd=[str(java8),"-Xms256m","-Xmx1024m","-XX:+UseSerialGC","-Dfile.encoding=UTF-8",
             "-Djava.io.tmpdir="+str(game/"tmp"),"-Djava.library.path="+str(snapshot/"source/natives"),
             "-javaagent:"+str(agent)+"="+str(config),"-cp",str(artifact)+os.pathsep+str(matrix/"inputs/deps/*"),
             "net.minecraft.client.main.Main","--version","mcp","--accessToken","0","--username","P0P1Smoke",
             "--uuid","00000000000000000000000000000000","--assetsDir",str(snapshot/"source/src/main/resources/assets"),
             "--assetIndex","1.8","--userProperties","{}","--gameDir",str(game),"--width","640","--height","360"]
        log=run/"launch.log"; started=time.perf_counter(); terminated=False; observed=False
        with log.open("wb") as sink:
            proc=subprocess.Popen(cmd,cwd=game,stdout=sink,stderr=subprocess.STDOUT,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
            while proc.poll() is None and time.perf_counter()-started < args.timeout:
                # Read process output without interacting with user windows.
                if "EXIT CustomMainMenu.drawScreen" in log.read_text(encoding="utf-8",errors="replace"):
                    observed=True;break
                time.sleep(0.2)
            if proc.poll() is None: proc.terminate();terminated=True
            try: proc.wait(timeout=15)
            except subprocess.TimeoutExpired: proc.kill();proc.wait(timeout=15)
        text=log.read_text(encoding="utf-8",errors="replace")
        events=[dict(nano=int(n),event=e) for n,e in re.findall(r"P0P1_OBSERVER (\d+) ([^\r\n]+)",text)]
        records.append(dict(mode=mode,status="menu-draw-return-observed" if observed else "exited-before-menu" if not terminated else "timeout-before-menu",
                            command=cmd,exitCode=proc.returncode,terminatedByHarness=terminated,processSeconds=time.perf_counter()-started,
                            artifactSha256=hashlib.sha256(artifact.read_bytes()).hexdigest(),events=events,
                            cacheControl="fresh JVM/gameDir; OS caches uncontrolled", observer="entry/exit instrumentation; exploratory cost, not uninstrumented latency",
                            visualRendering="pending-manual",worldAndRotation="pending-manual",discordPositiveBranch="not-covered"))
        (out/"report.json").write_text(json.dumps(dict(schema="tenacity-launch-smoke/1",observerSha256=hashlib.sha256(agent.read_bytes()).hexdigest(),records=records),indent=2)+"\n")
        print(mode,records[-1]["status"],flush=True)
    return 0 if all(r["status"]=="menu-draw-return-observed" for r in records) else 1


if __name__=="__main__": raise SystemExit(main())
