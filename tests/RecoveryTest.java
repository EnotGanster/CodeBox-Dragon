package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class RecoveryTest {
    public static void main(String[] args) throws Exception {
        File files=new File("files").getCanonicalFile();
        File projects=new File(files,"projects");
        File project=new File(projects,"Test");
        File stage=new File(files,"stage");
        assert project.mkdirs() && stage.mkdirs();
        File src=new File(project,"Main.java");
        Files.write(src.toPath(),"original".getBytes("UTF-8"));
        File update=new File(stage,"Main.java");
        Files.write(update.toPath(),"update".getBytes("UTF-8"));
        String before=DragonPatch.hash(src);
        String index="Test\n"+before+"\t"+DragonPatch.hash(update)+"\tMain.java\n";
        Files.write(new File(stage,DragonPatch.INDEX).toPath(),index.getBytes("UTF-8"));
        DragonPatch.validate(project,stage,Collections.singleton("Main.java"));
        File backup=null;
        for(int i=0;i<12;i++) backup=DragonCheckpoint.create(files,project);
        assert backup.getParentFile().list().length==10;
        DragonMobileCodeEditor.commitDraft(project,src,"draft",before,false);
        try {
            DragonMobileCodeEditor.commitDraft(project,src,"overwrite",before,false);
            throw new AssertionError("Lost conflict");
        } catch(IOException expected) {assert expected.getMessage().contains("измен");}
        try {
            DragonPatch.validate(project,stage,Collections.singleton("Main.java"));
            throw new AssertionError("Wrong base");
        } catch(IOException expected) {assert expected.getMessage().contains("версия");}
        DragonProjectRecovery.restore(backup,projects,"Restored");
        assert before.equals(DragonPatch.hash(new File(projects,"Restored/Main.java")));
        assert !before.equals(DragonPatch.hash(src));
        System.out.println("PASS RecoveryTest");
    }
}
