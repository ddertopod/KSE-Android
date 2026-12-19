package org.kseandroid.core;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static org.kseandroid.core.Binary.*;
import org.kseandroid.core.Storage.Source;

public final class ZipLayer implements Resources.Layer {
    final Source z;final File cache;final String label;final Map<String,Ent> entries=new TreeMap<>();final Map<String,File> extracted=new HashMap<>();
    long cdOff,cacheBytes;String prefix;
    record Ent(String full,byte[] name,int flags,int method,long crc,long c,long u,long off){}
    public ZipLayer(Source z,File cache,String label,String inherited)throws IOException{this.z=z;this.cache=cache;this.label=label;try{parse();List<String> keys=new ArrayList<>();for(String s:entries.keySet())if(s.equals("chitin.key")||s.endsWith("/chitin.key"))keys.add(s);
        check(keys.size()<=1,"Несколько chitin.key в OBB");prefix=keys.isEmpty()?inherited:keys.get(0).substring(0,keys.get(0).length()-10);check(prefix!=null,"В OBB нет chitin.key; выберите main первым");}catch(Exception e){z.close();throw e;}}
    public String prefix(){return prefix;}
    void parse()throws IOException{
        long size=z.size();check(size>=22,"Не ZIP OBB");int n=i(Math.min(size,65557));byte[] tail=z.read(size-n,n);int ep=-1;
        for(int j=n-22;j>=0;j--)if(u32(tail,j)==0x06054b50L&&j+22+u16(tail,j+20)==n){ep=j;break;}
        check(ep>=0,"OBB не ZIP");long e=size-n+ep,disk=u16(tail,ep+4),dd=u16(tail,ep+6),local=u16(tail,ep+8),count=u16(tail,ep+10),cd=u32(tail,ep+12);cdOff=u32(tail,ep+16);long limit=e;
        if(count==65535||local==65535||cd==0xffffffffL||cdOff==0xffffffffL){byte[] l=z.read(e-20,20);check(u32(l,0)==0x07064b50L&&u32(l,4)==0&&u32(l,16)==1,"ZIP64 locator");long p=u64(l,8);byte[] r=z.read(p,56);check(u32(r,0)==0x06064b50L&&u64(r,4)>=44&&p+12+u64(r,4)<=e-20,"ZIP64 запись");disk=u32(r,16);dd=u32(r,20);local=u64(r,24);count=u64(r,32);cd=u64(r,40);cdOff=u64(r,48);limit=p;}
        check(disk==0&&dd==0&&local==count&&count<=1000000&&cd<=128*1024*1024,"Неподдерживаемый ZIP");range(cdOff,cd,limit);
        byte[] d=z.read(cdOff,i(cd));int p=0;
        for(long j=0;j<count;j++){range(p,46,d.length);check(u32(d,p)==0x02014b50L,"ZIP central");int flags=u16(d,p+8),method=u16(d,p+10),nl=u16(d,p+28),xl=u16(d,p+30),cl=u16(d,p+32),di=u16(d,p+34);
            long crc=u32(d,p+16),c=u32(d,p+20),u=u32(d,p+24),o=u32(d,p+42);p+=46;range(p,(long)nl+xl+cl,d.length);byte[] nb=cut(d,p,nl);byte[] ex=cut(d,p+nl,xl);p+=nl+xl+cl;
            if(c==0xffffffffL||u==0xffffffffL||o==0xffffffffL||di==65535){int x=0;boolean found=false;while(x+4<=ex.length){int tag=u16(ex,x),len=u16(ex,x+2);x+=4;range(x,len,ex.length);if(tag==1){byte[] b=cut(ex,x,len);int y=0;if(u==0xffffffffL){u=u64(b,y);y+=8;}if(c==0xffffffffL){c=u64(b,y);y+=8;}if(o==0xffffffffL){o=u64(b,y);y+=8;}if(di==65535)di=i(u32(b,y));found=true;break;}x+=len;}check(found,"ZIP64 метаданные");}
            check(di==0,"Многодисковый ZIP");range(o,30,cdOff);
            String nm=text(nb,(flags&0x800)!=0?java.nio.charset.StandardCharsets.UTF_8:java.nio.charset.StandardCharsets.US_ASCII);boolean dir=nm.endsWith("/")||nm.endsWith("\\");String path=path(dir?nm.substring(0,nm.length()-1):nm);
            if(!dir)check(entries.put(path,new Ent(path,nb,flags,method,crc,c,u,o))==null,"Дубликат ZIP "+path);
        }check(p==d.length,"Лишние байты ZIP directory");
    }
    long payload(Ent e)throws IOException{byte[] h=z.read(e.off,30);check(u32(h,0)==0x04034b50L&&u16(h,6)==e.flags&&u16(h,8)==e.method,"ZIP local mismatch");check((e.flags&65)==0&&(e.method==0||e.method==8),"Шифрование/сжатие OBB не поддержано");int nl=u16(h,26),xl=u16(h,28);range(e.off+30,(long)nl+xl,cdOff);check(Arrays.equals(z.read(e.off+30,nl),e.name),"ZIP имя отличается");long p=e.off+30+nl+xl;range(p,e.c,cdOff);if(e.method==0)check(e.c==e.u,"Размер ZIP stored");return p;}
    public boolean has(String p){return entries.containsKey(prefix+path(p));}
    public Set<String> files(String folder){String f=prefix+path(folder)+"/";Set<String> r=new TreeSet<>();for(String s:entries.keySet())if(s.startsWith(f)){String n=s.substring(f.length());if(!n.contains("/"))r.add(n);}return r;}
    public String origin(){return label;}
    public Source open(String p)throws IOException{
        Ent e=entries.get(prefix+path(p));check(e!=null,"Нет ZIP ресурса "+p);long off=payload(e);
        if(e.method==0){return new Source(){public long size(){return e.u;}public byte[] read(long x,int n)throws IOException{range(x,n,e.u);byte[] b=z.read(off+x,n);if(x==0&&n==e.u){CRC32 c=new CRC32();c.update(b);check(c.getValue()==e.crc,"CRC ZIP");}return b;}public void close(){}};}
        File f=extracted.get(e.full);if(f!=null)return new Storage.FileSource(f);
        check(e.u<=2L*1024*1024*1024&&cacheBytes+e.u<=3L*1024*1024*1024,"Лимит кэша OBB");check(cache.getUsableSpace()>e.u+16*1024*1024,"Недостаточно места для распаковки BIF");
        f=File.createTempFile("kse-bif-",".bin",cache);CRC32 crc=new CRC32();long done=0;boolean ok=false;
        InputStream raw=new InputStream(){long pos=0;public int read()throws IOException{byte[] b=new byte[1];return read(b,0,1)==-1?-1:b[0]&255;}public int read(byte[] b,int at,int len)throws IOException{if(pos==e.c)return -1;int n=i(Math.min(len,e.c-pos));if(n==0)return 0;byte[] a=z.read(off+pos,n);System.arraycopy(a,0,b,at,n);pos+=n;return n;}};
        Inflater inf=new Inflater(true);
        try(InflaterInputStream in=new InflaterInputStream(raw,inf,32768);FileOutputStream out=new FileOutputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){done+=n;check(done<=e.u,"ZIP распаковка превышает размер");crc.update(b,0,n);out.write(b,0,n);}check(done==e.u&&crc.getValue()==e.crc&&inf.finished(),"CRC/размер распакованного ресурса");ok=true;}finally{inf.end();if(!ok)f.delete();}
        extracted.put(e.full,f);cacheBytes+=done;return new Storage.FileSource(f);
    }
    public void close()throws IOException{for(File f:extracted.values())f.delete();z.close();}
}
