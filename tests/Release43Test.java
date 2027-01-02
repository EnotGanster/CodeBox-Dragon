package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class Release43Test {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static void write(File f,String s)throws Exception{Files.write(f.toPath(),s.getBytes("UTF-8"));}
 public static void main(String[] args)throws Exception{
  File home=Files.createTempDirectory("dragon43").toFile(),p=new File(home,"Demo");p.mkdir();
  DragonResume queue=new DragonResume(home);
  List<String> plan=Arrays.asList("Demo","Game");
  queue.begin(plan,false,Collections.emptyList());
  queue.advance(plan,0,false,true,false);
  check(new DragonResume(home).pending(false).equals(Collections.singletonList("Game")));
  check(DragonWorkPolicy.limitHeap(4,140)==1&&DragonWorkPolicy.limitHeap(4,300)==2&&DragonWorkPolicy.limitHeap(1,500)==1);
  check(DragonWorkPolicy.compatibility(29,23).contains("Android 15 · слишком"));
  File old=new File(p,"Main.java"),added=new File(p,"extra.xml"),incoming=new File(home,"incoming");
  write(old,"before");write(incoming,"next");
  UpdateReview r=new UpdateReview();check(r.changed(old,incoming)&&r.changed(added,incoming));r.verify();
  ByteArrayOutputStream buf=new ByteArrayOutputStream();
  try(ZipOutputStream out=new ZipOutputStream(buf)){
   for(String name:new String[]{"Main.java","extra.xml",DragonPatch.INDEX}){
    out.putNextEntry(new ZipEntry(name));
    String data=name.equals(DragonPatch.INDEX)?"Demo\n"+DragonPatch.hash(old)+"\t"+DragonPatch.hash(incoming)+"\tMain.java\n-\t"+DragonPatch.hash(incoming)+"\textra.xml\n":"next";
    out.write(data.getBytes("UTF-8"));out.closeEntry();
   }
  }
  r.backup=ZipImportManager.extractStream(new ByteArrayInputStream(buf.toByteArray()),p,home,home,true).checkpoint;
  check(r.backup.isFile());write(added,"edited");
  try{r.undo(p);throw new AssertionError();}catch(IOException ok){}
  check(DragonPatch.hash(old).equals(DragonPatch.hash(incoming)));
  write(added,"next");r.undo(p);check(!added.exists()&&new String(Files.readAllBytes(old.toPath())).equals("before"));
  write(old,"package demo;\nclass Main {\nButton go;\nString token = \"not-a-real-key\";\n}");
  String log="1. ERROR in "+old+" (at line 3)\nButton cannot be resolved to a type\ntoken=not-a-real-key";
  String report=FixReport.report(home,p,log);
  check(report.contains("Button go;")&&!report.contains("not-a-real-key"));
  check("android.widget.Button".equals(DragonDoctor.suggestion("Button go;",log,false)));
  DragonChanges changes=new DragonChanges(p,Collections.singleton("Main.java"));
  changes.replace("Main.java","Button go;","Button run;");
  check(changes.diff().contains("run"));
  File ui=new File("../build/screens").getCanonicalFile();
  File layout=new File(ui,"app/src/main/res/layout");layout.mkdirs();
  for(int i=0;i<ScreenKit.names.length;i++){
   DragonLayout l=ScreenKit.template(i);
   String xml=l.xml();check(DragonLayout.read(xml).xml().equals(xml));
   ScreenKit.drawables(ui,l);write(new File(layout,"sample_"+i+".xml"),xml);
  }
  System.out.println("PASS queue, memory, SDK, patch, rollback, concurrent edit, masking, imports, JSON edits, 5 layouts");
 }
}
