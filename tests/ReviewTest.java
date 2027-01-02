package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
public class ReviewTest {
 public static void main(String[] args)throws Exception{
  Path dir=Files.createTempDirectory("review");
  File original=dir.resolve("old").toFile(), incoming=dir.resolve("new").toFile();
  Files.write(incoming.toPath(),new byte[]{7});
  for(int n=0;n<3;n++){
   if(n!=0)Files.write(original.toPath(),new byte[]{(byte)(n==1?7:8)});
   UpdateReview snapshot=new UpdateReview();
   if(snapshot.changed(original,incoming)!=(n!=1))throw new AssertionError();
   snapshot.verify();
   if(n==2)Files.delete(original.toPath());else Files.write(original.toPath(),new byte[]{9});
   try{snapshot.verify();throw new AssertionError();}catch(IOException expected){}
  }
  System.out.println("PASS stale review: creation, edit, deletion");
 }
}
