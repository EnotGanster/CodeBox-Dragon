package com.example.codeboxtest;

import java.io.*;
import java.nio.file.Files;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;

/** ECJ resolves the Java 8 bootstrap symbols before D8 desugars lambdas.
 * Keep this declaration outside both program classes and runtime libraries. */
final class DragonLambda implements Opcodes {
    static File symbols(File platform, File work) throws IOException {
        String name="java/lang/invoke/LambdaMetafactory";
        try(ZipFile jar=new ZipFile(platform)){
            if(jar.getEntry(name+".class")!=null)return null;
        }
        File dir=new File(work,"ecj-symbols");
        File target=new File(dir,name+".class");
        Files.createDirectories(target.getParentFile().toPath());
        ClassWriter writer=new ClassWriter(0);
        writer.visit(V1_8,ACC_PUBLIC|ACC_FINAL|ACC_SUPER,name,null,"java/lang/Object",null);
        String start="(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;";
        String end=")Ljava/lang/invoke/CallSite;";
        int flags=ACC_PUBLIC|ACC_STATIC|ACC_NATIVE;
        writer.visitMethod(flags,"metafactory",start+"Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;"+end,null,null).visitEnd();
        writer.visitMethod(flags|ACC_VARARGS,"altMetafactory",start+"[Ljava/lang/Object;"+end,null,null).visitEnd();
        writer.visitEnd();
        Files.write(target.toPath(),writer.toByteArray());
        return dir;
    }
}
