package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class HealthTest {
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory(new File(".").toPath(),"tools").toFile();
        assert !DragonHealth.ready(root);
        for(String tool:new String[]{"android.jar","d8.jar","ecj-dex.jar"}) {
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(new File(root,tool)))) {
                zip.putNextEntry(new ZipEntry(tool.equals("android.jar")?"android/app/Activity.class":"classes.dex"));
                zip.write(1);zip.closeEntry();
            }
        }
        assert DragonHealth.ready(root);
        Files.write(new File(root,"d8.jar").toPath(),new byte[]{0});
        assert !DragonHealth.ready(root);
        File java=new File(root,"One.java");
        Files.write(java.toPath(),new byte[]{-17,-69,-65,65,66});
        File copy=DragonHealth.withoutBom(java,root,0);
        assert java.length()==5 && copy.length()==2;
        assert DragonHealth.withoutBom(copy,root,1)==copy;
        File out=new File(root,"diag.zip");
        DragonHealth.export(out,root,31,8,384,1000,"password=SECRET\n/private/SECRET\nD8: 44 мс\nOutOfMemoryError",1,0);
        try(ZipFile zip=new ZipFile(out)) {
            assert zip.size()==3;
            for(String name:new String[]{"device.txt","tools.txt","build.txt"}) {
                try(Scanner scan=new Scanner(zip.getInputStream(zip.getEntry(name)),"UTF-8")) {
                    String data=scan.useDelimiter("\\A").next();
                    assert !data.contains("SECRET");
                    if(name.equals("build.txt")) assert data.contains("44 мс") && data.contains("debug");
                }
            }
        }
        DragonResume queue=new DragonResume(root);
        queue.save(Arrays.asList("A","B"),true);
        assert queue.pending(false).isEmpty();
        assert queue.pending(true).equals(Arrays.asList("A","B"));
        queue.save(Collections.singletonList("B"),true);
        assert queue.pending(true).equals(Collections.singletonList("B"));
        queue.save(Collections.emptyList(),true);
        assert queue.pending(true).isEmpty();
        System.out.println("PASS interrupted queue recovery, BOM copy, tool validation and diagnostic privacy");
    }
}
