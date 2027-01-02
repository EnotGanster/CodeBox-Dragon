package com.example.codeboxtest;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.CRC32;
import static java.nio.charset.StandardCharsets.UTF_8;

// The runtime contains aligned ZIP local records. Append stored scripts and rebuild both indices.
final class KartPack {
    private static final String[] PARTS={"engine1.bin", "engine2.bin", "directory.bin", "index.bin"};
    private static final String[] HASH={"504db1604cb6731c4d6d2f328f7862d4c11dec4ea4f9bb3180e2ba52314a3572", "9d060869ef963f6759a1c7cde36a1b36e69cde947532fdc1cefeac8cc6057e3a", "6b07bc38067e2017dbaeb87ab3f56d1a2e4ccd68be123aea6dd9e5210b374f63", "84e2cdbe8ae1c0e9bdc811d1fcdff9daf89662bd0dc88b6e24770928945b0ce5"};
    private static final String[] REQUIRED={"AdaptiveProfile.gd", "Appearance.gd", "BotAgent.gd", "BotCatalog.gd", "BotVoiceDirector.gd", "CardArt.gd", "CardButton.gd", "CardMotion.gd", "LanTable.gd", "Main.gd", "Main.tscn", "PortraitAtlas.gd", "PortraitAvatar.gd", "PortraitMood.gd", "SoloGame.gd", "Splash.gd", "TableBoard.gd", "TricksterReview.gd"};
    static void le(OutputStream w,long n,int bytes)throws IOException{
        for(int i=0;i<bytes;i++){w.write((int)n&255); n>>>=8;}
    }
    static void read(File f,OutputStream out,String expected)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new BufferedInputStream(new FileInputStream(f))){
            byte[] b=new byte[65536]; int n;
            while((n=in.read(b))!=-1){md.update(b,0,n);out.write(b,0,n);}
        }
        StringBuilder hex=new StringBuilder();
        for(byte x:md.digest())hex.append(String.format(Locale.US,"%02x",x&255));
        if(!hex.toString().equals(expected))throw new IOException("Повреждён компонент Kart "+f.getName());
    }
    static void entry(DataOutputStream out,ByteArrayOutputStream dir,String file,byte[] data)throws IOException{
        byte[] name=("assets/"+file).getBytes(UTF_8);
        CRC32 crc=new CRC32();crc.update(data);
        int offset=out.size(),pad=(4-((offset+30+name.length)%4))%4;
        if(pad>0)pad+=4;
        for(OutputStream w:new OutputStream[]{out,dir}){
            boolean central=w==dir;
            le(w,central?0x02014b50:0x04034b50,4);
            if(central)le(w,20,2);
            le(w,20,2);le(w,0,6);le(w,0x21,2);
            le(w,crc.getValue(),4);le(w,data.length,4);le(w,data.length,4);
            le(w,name.length,2);le(w,central?0:pad,2);
            if(central){le(w,0,10);le(w,offset,4);}
            w.write(name);
            if(!central && pad>0){le(w,0xcafe,2);le(w,pad-4,2);le(w,0,pad-4);}
        }
        out.write(data);
    }
    static void build(File root,File target)throws Exception{
        File tmp=File.createTempFile("kart-", ".tmp",target.getParentFile());
        try{
            assemble(root,tmp);
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }finally{tmp.delete();}
    }
    static void assemble(File root,File tmp)throws Exception{
        File game=new File(root,"game"),runtime=new File(root,"runtime");
        if(Files.isSymbolicLink(game.toPath())||Files.isSymbolicLink(runtime.toPath()))throw new IOException("Проверьте папки Kart");
        TreeSet<String> files=new TreeSet<>();
        File[] list=game.listFiles();
        if(list==null)throw new IOException("Нет папки game");
        for(File f:list)if(f.getName().matches("[A-Za-z0-9_]{1,90}[.](gd|tscn)"))files.add(f.getName());
        for(String s:REQUIRED)if(!files.contains(s))throw new IOException("Отсутствует game/"+s);
        if(files.size()>512)throw new IOException("Слишком много скриптов");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp),131072))){
            ByteArrayOutputStream dir=new ByteArrayOutputStream(),index=new ByteArrayOutputStream();
            for(int i=0;i<4;i++){
                File f=new File(runtime,PARTS[i]);
                if(!f.isFile()||Files.isSymbolicLink(f.toPath())||f.length()>(i<2?50000000:1000000))throw new IOException(PARTS[i]);
                read(f,i<2?out:(i==2?dir:index),HASH[i]);
            }
            byte[] h=index.toByteArray();index.reset();index.write(h,0,104);
            le(index,178+files.size(),4);index.write(h,108,h.length-108);
            for(String name:files){
                File f=new File(game,name);
                if(!f.isFile()||Files.isSymbolicLink(f.toPath())||f.length()==0||f.length()>2097152)throw new IOException(name);
                byte[] data=Files.readAllBytes(f.toPath()),path=name.getBytes(UTF_8);
                entry(out,dir,name,data);
                int len=(path.length+3)&~3;
                le(index,len,4);index.write(path);le(index,0,len-path.length);
                le(index,0,8);le(index,data.length,8);
                index.write(MessageDigest.getInstance("MD5").digest(data));le(index,0,4);
            }
            entry(out,dir,"assets.sparsepck",index.toByteArray());
            int start=out.size(),count=277+files.size();
            dir.writeTo(out);
            le(out,0x06054b50,4);le(out,0,4);le(out,count,2);le(out,count,2);
            le(out,dir.size(),4);le(out,start,4);le(out,0,2);
        }
    }
}
