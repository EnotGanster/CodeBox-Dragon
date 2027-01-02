package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
public class ShelfTest {
 static File base;
 static File run(String...paths)throws Exception{
  ByteArrayOutputStream buf=new ByteArrayOutputStream();
  try(ZipOutputStream z=new ZipOutputStream(buf)){
    for(String path:paths){z.putNextEntry(new ZipEntry(path));z.write(1);z.closeEntry();}
  }
  File dest=Files.createTempDirectory(base.toPath(),"repo").toFile();
  ZipImportManager.extractStream(new ByteArrayInputStream(buf.toByteArray()),dest,base,base,false,true);
  return dest;
 }
 public static void main(String[] args)throws Exception{
  base=Files.createTempDirectory("shelf").toFile();
  for(String path:new String[]{"web/index.html","project.godot","ProjectSettings/ProjectVersion.txt","a.uproject","app/src/main/AndroidManifest.xml",".github/workflows/test.yml"}){
    if(!new File(run("owner-repo-id/"+path),path).isFile())throw new AssertionError(path);
  }
  for(String bad:new String[]{"other/file","repo/../escape","/repo/f"}){
    try{run("repo/a",bad);throw new AssertionError(bad);}catch(IOException ok){}
  }
  String repo="abc/1-my.repo";
  String n=GitHubShelf.localName(repo,base);
  if(!n.equals("App_1_my_repo")||!new File(base,n).mkdir()||!GitHubShelf.localName(repo,base).equals(n+"_2"))throw new AssertionError();
  System.out.println("PASS 6 layouts, 3 bad archives, naming and conflict");
 }
}
