package com.example.codeboxtest;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.zip.*;
import java.util.stream.*;

public final class SelfBuildTest {
    static File file(String path){return new File(path).getAbsoluteFile();}
    static List<File> files(File dir,String suffix)throws Exception{
        try(Stream<Path> paths=Files.walk(dir.toPath())){
            return paths.filter(p->p.toString().endsWith(suffix)).sorted().map(Path::toFile).collect(Collectors.toList());
        }
    }
    public static void main(String[] args)throws Exception{
        File work=file("."),project=file("DragonSelf"),cache=file("cache");
        Files.createDirectories(project.toPath());Files.createDirectories(cache.toPath());
        try(InputStream input=new FileInputStream(args[0])){
            ZipImportManager.ImportResult result=ZipImportManager.extractStream(input,project,cache,work,false);
            assert result.imported>100;
            System.out.println("PASS ZIP import "+result.imported+" files");
        }
        File base=new File(project,"app/src/main"), manifest=new File(base,"AndroidManifest.xml");
        File src=new File(base,"java"), platform=new File(args[1]),aapt=new File(args[2]);
        File flats=file("flats"),gen=file("gen"),classes=file("classes"),dex=file("dex");
        for(File d:new File[]{flats,gen,classes,dex})Files.createDirectories(d.toPath());
        StringBuilder log=new StringBuilder();
        DragonInputs inputs=new DragonInputs(project,manifest,log);
        new DragonDependencies(project,work).attach(inputs,log);
        assert inputs.jars.size()==2 && inputs.libs.size()==1;
        DragonVersion version=DragonVersion.prepare(project,work);
        assert version.code>0;
        DragonApkBuilder.execAapt(Arrays.asList(args[2],"compile","--dir",new File(base,"res").getPath(),"-o",flats.getPath()),work,file("compile.log"),log);
        File res=file("resources.apk");
        List<String> link=new ArrayList<>(Arrays.asList(args[2],"link","-o",res.getPath(),"-I",args[1],"--manifest",manifest.getPath(),"--java",gen.getPath(),"--min-sdk-version","26","--target-sdk-version","28"));
        DragonVersion.link(link,version.code);
        new DragonAar(inputs,work,log).link(link,aapt,work,files(flats,".flat"),log);
        Collections.addAll(link,"-A",new File(base,"assets").getPath());
        DragonApkBuilder.execAapt(link,work,file("link.log"),log);
        System.out.println("PASS offline dependencies, AAPT2 and version "+version.code);
        List<File> sources=files(src,".java");sources.addAll(files(gen,".java"));
        ClassLoader loader=SelfBuildTest.class.getClassLoader();
        DragonStage stage=new DragonStage(cache,project.getName(),log);
        try{
            new DragonIncremental(stage,stage.key("rc1",platform),src,sources,classes,log,
                (batch,out,report)->DragonApkBuilder.runEcj(loader,platform,out,batch,inputs,report)).compile();
        }finally{Files.write(file("ecj.log").toPath(),log.toString().getBytes("UTF-8"));}
        List<File> compiled=files(classes,".class");
        assert !new File(classes,"java/lang/invoke/LambdaMetafactory.class").exists();
        System.out.println("PASS ECJ "+sources.size()+" sources, "+compiled.size()+" classes");
        DragonApkBuilder.runDex(loader,Class.forName("com.android.tools.r8.D8"),platform,dex,compiled,inputs,log);
        File unsigned=file("unsigned.apk"),signed=file("self.apk");
        DragonApkBuilder.packageUnsigned(res,files(dex,".dex").toArray(new File[0]),inputs.libs,unsigned);
        char[] pass="test-rc1-only".toCharArray();
        DragonSigning key=DragonSigning.open(DragonPortable.create(pass,"PKCS12"),pass);
        DragonApkV2Signer.signWithKey(unsigned,signed,key.key,key.cert);
        DragonApkV2Signer.verifySigned(signed);
        try(ZipFile zip=new ZipFile(signed)){
            for(String name:new String[]{"lib/arm64-v8a/libaapt2.so","assets/dragon-build.yml","classes.dex","resources.arsc"})
                assert zip.getEntry(name)!=null:name;
            for(File raw:files(new File(base,"res/raw"),"")){
                if(!raw.isFile())continue;
                ZipEntry entry=zip.getEntry("res/raw/"+raw.getName());
                assert entry!=null && entry.getSize()==raw.length():raw;
            }
        }
        version.commit();
        assert DragonVersion.prepare(project,work).code==version.code+1;
        System.out.println("PASS D8, package, native tool, raw resources, v1/v2/v3 and next version");
    }
}
