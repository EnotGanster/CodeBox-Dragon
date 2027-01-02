package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class PreviewTest {
 public static void main(String[] args)throws Exception{
  File home=Files.createTempDirectory("dragon-preview").toFile();
  ZipProbe.verify(home);
  File root=new File(home,"Demo");root.mkdir();
  try(InputStream in=new FileInputStream("app/src/main/assets/dragon-build.yml")){
    DragonStarter.write(root,true,in);
    NativeStarter.add(root);
  }
  File point=DragonCheckpoint.create(home,root);
  if(!CheckpointDiff.diff(root,point).contains("Изменений: 0 "))throw new AssertionError();
  Files.write(root.toPath().resolve("gradle.properties"),new byte[]{1});
  Files.delete(root.toPath().resolve("app/src/main/cpp/dragon.cpp"));
  Files.write(root.toPath().resolve("test.txt"),new byte[]{2});
  String report=CheckpointDiff.diff(root,point);
  if(!report.contains("Изменений: 3 ")||!report.contains("+ test.txt")||!report.contains("~ gradle.properties")||!report.contains("− app/src/main/cpp/dragon.cpp"))throw new AssertionError(report);
  File restored=DragonProjectRecovery.restore(point,home,"Restored").project;
  if(!CheckpointDiff.diff(restored,point).contains("Изменений: 0 "))throw new AssertionError();
  for(String path:new String[]{"gradle.properties","app/src/main/cpp/dragon.cpp","app/src/main/cpp/CMakeLists.txt"})DragonRemote.source(path);
  System.out.println("PASS ZIP, native template, backup, diff, recovery, remote paths: "+restored);
 }
}
