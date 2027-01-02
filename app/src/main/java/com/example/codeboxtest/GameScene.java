package com.example.codeboxtest;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Positions and sizes are fractions of a 16:9 stage. */
final class GameScene {
    static final class Actor {
        String image,sound="";
        int x=500,y=500,size=160,frames=1,fps=8,motion=0;
        Actor(String path){image=path;}
        String encode(){
            return enc(image)+" "+enc(sound)+" "+x+" "+y+" "+size+" "+frames+" "+fps+" "+motion;
        }
        static String enc(String v){return Base64.getEncoder().encodeToString(v.getBytes(UTF_8));}
        static String dec(String v){return new String(Base64.getDecoder().decode(v),UTF_8);}
        static Actor parse(String line)throws IOException{
            try{
                String[] s=line.split(" ");
                Actor a=new Actor(dec(s[0]));a.sound=dec(s[1]);
                a.x=Integer.parseInt(s[2]);a.y=Integer.parseInt(s[3]);a.size=Integer.parseInt(s[4]);
                a.frames=Integer.parseInt(s[5]);a.fps=Integer.parseInt(s[6]);a.motion=Integer.parseInt(s[7]);
                if(s.length!=8||a.x<0||a.x>1000||a.y<0||a.y>1000||a.size<30||a.size>600||
                    a.frames<1||a.frames>32||a.fps<1||a.fps>30||a.motion<0||a.motion>2)throw new IOException("Настройки объекта");
                return a;
            }catch(RuntimeException e){throw new IOException("Повреждён объект сцены",e);}
        }
    }
    static File media(File root,String name,boolean audio)throws IOException{
        if(!name.matches(audio?"(?i).+[.](mp3|wav|ogg|m4a|aac)":"(?i).+[.](png|jpg|jpeg|webp)"))
            throw new IOException("Неизвестный ресурс");
        File f=DragonMobileCodeEditor.validateFile(root,new File(root,name));
        if(f.length()>16*1024*1024)throw new IOException("Ресурс больше 16 МиБ");
        return f;
    }
    static String copy(File root,File dir,String name,boolean audio,Map<File,String> saved)throws IOException{
        if(name.isEmpty()&&audio)return "";
        File f=media(root,name,audio);
        if(!saved.containsKey(f)){
            long total=f.length();
            for(File prior:saved.keySet())total+=prior.length();
            if(total>199L*1024*1024)throw new IOException("Медиа сцены превышают 199 МиБ");
            String dest="asset"+saved.size()+name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
            Files.copy(f.toPath(),new File(dir,dest).toPath());saved.put(f,dest);
        }
        return saved.get(f);
    }
    static void export(File root,File destination,List<Actor> items)throws IOException{
        if(items.isEmpty()||items.size()>16)throw new IOException("Сцена должна содержать 1–16 объектов");
        File dir=new File(destination,"web");
        Files.createDirectory(dir.toPath());
        Map<File,String> saved=new HashMap<>();
        StringBuilder js=new StringBuilder("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><style>body{margin:0;background:#101928;display:grid;place-items:center;height:100vh}canvas{width:min(100vw,177.7778vh);touch-action:none}</style><canvas width=1600 height=900></canvas><script>const c=document.querySelector('canvas'),g=c.getContext('2d'),actors=[];\n");
        for(Actor a:items){
            Actor.parse(a.encode());
            String img=copy(root,dir,a.image,false,saved),snd=copy(root,dir,a.sound,true,saved);
            js.append("{let img=new Image();img.src='").append(img).append("';actors.push({img,snd:'").append(snd)
                .append("',x:").append(a.x).append("*1.6,y:").append(a.y).append("*.9,w:").append(a.size)
                .append("*1.6,n:").append(a.frames).append(",fps:").append(a.fps).append(",m:").append(a.motion).append("})}\n");
        }
        js.append("function render(t){g.clearRect(0,0,1600,900);for(const a of actors){let i=a.img;if(!i.naturalWidth)continue;let w=i.naturalWidth/a.n,h=a.w*i.naturalHeight/w,s=Math.sin(t*.003);a.l=a.x-a.w/2+(a.m===1?128*s:0);a.t=a.y-h/2+(a.m===2?72*s:0);a.h=h;g.drawImage(i,Math.floor(t*a.fps/1000)%a.n*w,0,w,i.naturalHeight,a.l,a.t,a.w,h)}requestAnimationFrame(render)}requestAnimationFrame(render);")
          .append("c.onpointerdown=e=>{let r=c.getBoundingClientRect(),x=(e.clientX-r.left)*1600/r.width,y=(e.clientY-r.top)*900/r.height;for(let a of [...actors].reverse())if(x>=a.l&&x<a.l+a.w&&y>=a.t&&y<a.t+a.h){if(a.snd){let p=a.player||(a.player=new Audio(a.snd));p.currentTime=0;p.play().catch(()=>{})}break}};</script>");
        Files.write(new File(dir,"index.html").toPath(),js.toString().getBytes(UTF_8),StandardOpenOption.CREATE_NEW);
    }
}
