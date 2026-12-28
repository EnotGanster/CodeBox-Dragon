package com.example.codeboxtest;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;

/** Merge into a private work copy. Unsupported policy decisions fail before linking. */
final class DragonManifest {
    private static final String A="http://schemas.android.com/apk/res/android";
    private static final String T="http://schemas.android.com/tools";
    private final Document doc;
    private final Element root, app;
    private final String id;
    private final Map<String,String> authorities=new HashMap<>();

    static Element parse(File file) throws Exception {
        if(!file.isFile() || file.length()>2097152) throw new IOException("AndroidManifest.xml");
        byte[] xml=Files.readAllBytes(file.toPath());
        String raw=new String(xml,"UTF-8");
        if(raw.contains("<!DOCTYPE") || raw.indexOf(0)>=0) throw new IOException("Недопустимый XML");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        DocumentBuilder p=f.newDocumentBuilder();
        p.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("Внешние ссылки запрещены");});
        return p.parse(new ByteArrayInputStream(xml)).getDocumentElement();
    }

    DragonManifest(File manifest) throws Exception {
        root=parse(manifest);
        doc=root.getOwnerDocument();
        app=(Element)root.getElementsByTagName("application").item(0);
        id=root.getAttribute("package");
        if(app==null || id.isEmpty()) throw new IOException("Проверьте application и package");
        root.setAttributeNS("http://www.w3.org/2000/xmlns/","xmlns:android",A);
    }

    private static List<Element> children(Element e) {
        List<Element> list=new ArrayList<>();
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling()) if(n instanceof Element) list.add((Element)n);
        return list;
    }

    private static String qualified(String pkg,String name) {
        if(name.isEmpty() || name.contains("${")) return name;
        return name.startsWith(".")?pkg+name:name.contains(".")?name:pkg+"."+name;
    }

    private void normalize(Element e,String pkg) throws IOException {
        NamedNodeMap attrs=e.getAttributes();
        for(int i=attrs.getLength()-1;i>=0;i--) {
            Attr attr=(Attr)attrs.item(i);
            if(T.equals(attr.getNamespaceURI())) {
                if(!"node".equals(attr.getLocalName()) || !"merge".equals(attr.getValue()))
                    throw new IOException("Неподдерживаемая директива "+attr.getName());
                e.removeAttributeNode(attr);
                continue;
            }
            String v=attr.getValue().replace("${applicationId}",id);
            if(v.contains("${")) throw new IOException("Неизвестный параметр "+v);
            attr.setValue(v);
        }
        if(e.getTagName().matches("activity|activity-alias|provider|service|receiver")) {
            for(String key:new String[]{"name","targetActivity","parentActivityName"}) {
                if(e.hasAttributeNS(A,key)) e.setAttributeNS(A,"android:"+key,qualified(pkg,e.getAttributeNS(A,key)));
            }
        }
        for(Element child:children(e)) normalize(child,pkg);
    }

    private static Element existing(Element parent,Element item) {
        String name=item.getAttributeNS(A,"name");
        for(Element e:children(parent))
            if(e.getTagName().equals(item.getTagName()) && e.getAttributeNS(A,"name").equals(name)) return e;
        return null;
    }

    private void combine(Element parent,Element item) throws IOException {
        String tag=item.getTagName(),name=item.getAttributeNS(A,"name");
        if(tag.equals("intent-filter")) {parent.appendChild(doc.importNode(item,true));return;}
        if(name.isEmpty()) throw new IOException("Не указан android:name для "+tag);
        Element dest=existing(parent,item);
        if(dest==null) {parent.appendChild(doc.importNode(item,true));return;}
        NamedNodeMap attrs=item.getAttributes();
        for(int i=0;i<attrs.getLength();i++) {
            Attr attr=(Attr)attrs.item(i);
            if(!A.equals(attr.getNamespaceURI())) continue;
            String k=attr.getLocalName();
            if(dest.hasAttributeNS(A,k) && !dest.getAttributeNS(A,k).equals(attr.getValue()))
                throw new IOException("Конфликт "+tag+" "+name+" android:"+k);
            dest.setAttributeNS(A,"android:"+k,attr.getValue());
        }
        for(Element c:children(item)) combine(dest,c);
    }

    File merge(List<Element> libraries,File work) throws Exception {
        normalize(root,id);
        for(Element lib:libraries) {
            String pkg=lib.getAttribute("package");
            normalize(lib,pkg);
            for(Element e:children(lib)) {
                String tag=e.getTagName();
                if(tag.equals("uses-sdk")) continue;
                if(tag.equals("uses-permission") || tag.equals("uses-permission-sdk-23")) {
                    if(existing(root,e)==null) throw new IOException("Нужно слияние манифеста: подтвердите разрешение в проекте "+e.getAttributeNS(A,"name"));
                } else if(tag.equals("application")) {
                    if(e.hasAttributes()) throw new IOException("Проверьте атрибуты application в "+pkg);
                    for(Element item:children(e)) {
                        if(!item.getTagName().matches("activity|activity-alias|provider|service|receiver|meta-data|uses-library"))
                            throw new IOException("Нужно слияние манифеста для "+item.getTagName());
                        combine(app,item);
                    }
                } else if(tag.equals("uses-feature")) combine(root,e);
                else throw new IOException("Нужно слияние манифеста для "+tag);
            }
        }
        for(Element item:children(app)) if(item.getTagName().equals("provider")) {
            String name=item.getAttributeNS(A,"name");
            for(String authority:item.getAttributeNS(A,"authorities").split(";")) {
                if(authority.isEmpty() || authorities.put(authority,name)!=null)
                    throw new IOException("Конфликт authorities: "+authority);
            }
        }
        File merged=new File(work,"AndroidManifest.xml");
        Transformer t=TransformerFactory.newInstance().newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
        try(OutputStream out=new FileOutputStream(merged)) {t.transform(new DOMSource(doc),new StreamResult(out));}
        return merged;
    }
}
