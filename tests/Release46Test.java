package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class Release46Test {
 public static void main(String[] args)throws Exception{
  assert BridgeTools.newer("v4.10.0","4.6.0")&&!BridgeTools.newer("v4.3.0","4.6.0");
  assert BridgeTools.address("https://github.com/first/demo/tree/dev/ui")[1].equals("dev/ui");
  try{BridgeTools.address("https://example.com/a/b");throw new AssertionError();}catch(IOException expected){}
  Path tmp=Files.createTempDirectory("studio"),demo=Files.createDirectory(tmp.resolve("Demo"));
  GameScene.Actor item=new GameScene.Actor("sprite.png");item.motion=1;
  assert GameScene.Actor.parse(item.encode()).encode().equals(item.encode());
  item.frames=33;
  try{GameScene.Actor.parse(item.encode());throw new AssertionError();}catch(IOException expected){}
  item.frames=1;
  Files.copy(Paths.get("app/src/main/res/mipmap-mdpi/ic_codebox_dragon.png"),tmp.resolve("sprite.png"));
  GameScene.export(tmp.toFile(),demo.toFile(),Arrays.asList(item,item));
  assert GameEngine.detect(demo.toFile()).equals("Web");
  assert demo.resolve("web").toFile().list().length==2;
  try(InputStream in=Files.newInputStream(Paths.get("app/src/main/assets/GameActivity.txt"))){
   File built=GameEngine.prepare(demo.toFile(),tmp.resolve("export").toFile(),in);
   assert new File(built,"app/src/main/assets/index.html").isFile();
  }
  File zip=tmp.resolve("cloud.zip").toFile();
  try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(zip))){
    z.putNextEntry(new ZipEntry("debug/demo.apk"));
    if(args.length>0)Files.copy(Paths.get(args[0]),z);else z.write(4);
    z.closeEntry();
  }
  assert BridgeTools.names(zip).equals(Collections.singletonList("debug/demo.apk"));
  if(args.length>0){
    File result=BridgeTools.extract(zip,"debug/demo.apk",tmp.toFile());
    assert DragonPatch.hash(result).equals(DragonPatch.hash(new File(args[0])));
  }else try{BridgeTools.extract(zip,"debug/demo.apk",tmp.toFile());throw new AssertionError();}catch(IOException expected){}
  System.out.println("PASS scene, Web project, artifact, versions, branch mapping "+demo);
 }
}
