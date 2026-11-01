"""Start the real Swing entry point in an isolated directory and capture its windows."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess


SOURCE = r'''import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import net.allenpixel.obfuscator.Lira;
import net.allenpixel.obfuscator.ProductInfo;
import net.allenpixel.obfuscator.core.ui.LiraMainWindow;
import net.allenpixel.obfuscator.core.ui.dialog.AboutDialog;

public class GuiProbe {
 static Path out;
 static void capture(Window window, String name) throws Exception {
  if(window.getWidth()<1||window.getHeight()<1)throw new AssertionError("Empty window");
  BufferedImage image=new BufferedImage(window.getWidth(),window.getHeight(),BufferedImage.TYPE_INT_ARGB);
  Graphics2D graphics=image.createGraphics();try{window.paintAll(graphics);}finally{graphics.dispose();}
  ImageIO.write(image,"png",out.resolve(name).toFile());
 }
 static void labels(Container container, java.util.List<String> result) {
  for(Component child:container.getComponents()) {
   if(child instanceof JLabel)result.add(((JLabel)child).getText());
   if(child instanceof Container)labels((Container)child,result);
  }
 }
 static void fail(Throwable failure){failure.printStackTrace();System.exit(2);}
 public static void main(String[] args) throws Exception {
  out=Paths.get(args[0]);
  Toolkit.getDefaultToolkit().addAWTEventListener(event->{
   if(event instanceof WindowEvent && event.getID()==WindowEvent.WINDOW_OPENED)
    ((Window)event.getSource()).setLocation(-20000,-20000);
  },AWTEvent.WINDOW_EVENT_MASK);
  javax.swing.Timer timeout=new javax.swing.Timer(20000,event->fail(new AssertionError("GUI startup timeout")));
  timeout.setRepeats(false);timeout.start();
  SwingUtilities.invokeAndWait(()->{
   javax.swing.Timer verify=new javax.swing.Timer(1500,event->{
    try {
     LiraMainWindow main=null;
     for(Window window:Window.getWindows())if(window instanceof LiraMainWindow)main=(LiraMainWindow)window;
     if(main==null||!main.isShowing()||!main.getTitle().equals("Lira"))throw new AssertionError("Main window identity");
     capture(main,"main-window.png");
     final Frame owner=main;
     javax.swing.Timer aboutCheck=new javax.swing.Timer(500,aboutEvent->{
      try {
       Dialog about=null;
       for(Window window:Window.getWindows())if(window instanceof AboutDialog)about=(Dialog)window;
       if(about==null||!about.isShowing())throw new AssertionError("About dialog missing");
       java.util.List<String> text=new ArrayList<>();labels(about,text);
       if(!text.contains("Lira")||!text.contains("Version 1.0.0")||text.size()!=4)throw new AssertionError(text);
       capture(about,"about-window.png");
       ImageIO.write((BufferedImage)ProductInfo.createIcon(),"png",out.resolve("icon.png").toFile());
       about.dispose();
      }catch(Throwable failure){fail(failure);}
     });
     aboutCheck.setRepeats(false);aboutCheck.start();
     new AboutDialog((JFrame)owner,"About Lira",null);
     for(Window window:Window.getWindows())window.dispose();
     System.out.println("gui-contracts-ok");System.exit(0);
    }catch(Throwable failure){fail(failure);}
   });
   verify.setRepeats(false);verify.start();Lira.main(new String[0]);
  });
 }
}'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("tool-jar", "jdk-home", "out"):
        parser.add_argument("--" + key, type=Path, required=True)
    args = parser.parse_args()
    tool = args.tool_jar.resolve()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    source = out / "GuiProbe.java"
    source.write_text(SOURCE, encoding="utf-8")
    compiler = args.jdk_home.resolve() / "bin/javac.exe"
    java = args.jdk_home.resolve() / "bin/java.exe"
    compiled = subprocess.run([str(compiler), "--release", "8", "-cp", str(tool), "-d", str(out), str(source)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (out / "compile.log").write_bytes(compiled.stdout)
    if compiled.returncode:
        raise RuntimeError("GUI probe compilation failed: " + str(out))
    import os
    completed = subprocess.run([str(java), "-Xverify:all", "-cp", str(out) + os.pathsep + str(tool), "GuiProbe", str(out)], cwd=out,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
    (out / "run.log").write_bytes(completed.stdout)
    if completed.returncode or b"gui-contracts-ok" not in completed.stdout:
        raise RuntimeError("GUI probe failed: " + str(out))
    report = dict(schema="lira-gui-check/1", status="passed", toolSha256=hashlib.sha256(tool.read_bytes()).hexdigest(),
                  images={name: hashlib.sha256((out / name).read_bytes()).hexdigest() for name in ("main-window.png", "about-window.png", "icon.png")})
    (out / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
