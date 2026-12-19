package org.kseandroid.core;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static org.kseandroid.core.Binary.*;
import org.kseandroid.core.Storage.*;
public final class Resources implements AutoCloseable {
    public interface Layer extends AutoCloseable {
        boolean has(String p)throws IOException;
        Source open(String p)throws IOException;
        Set<String> files(String folder)throws IOException;
        String origin();
        default void close()throws IOException{}
    }
    public static class DirLayer implements Layer{
        final Doc root;final String label;
        final Map<String,Map<String,Doc>> directories=new HashMap<>();
        public DirLayer(Doc root,String label){this.root=root;this.label=label;}
        Map<String,Doc> children(Doc d)throws IOException{
            Map<String,Doc> c=directories.get(d.identity());if(c!=null)return c;
            c=new TreeMap<>();for(Doc x:d.children())check(c.put(lower(x.name()),x)==null,"Конфликт имён: "+x.name());
            directories.put(d.identity(),c);return c;
        }
        Doc resolve(String p)throws IOException{Doc d=root;for(String part:p.split("/")){if(part.isEmpty())continue;if(d==null||!d.directory())return null;d=children(d).get(lower(part));}return d;}
        public boolean has(String p)throws IOException{Doc d=resolve(p);return d!=null&&!d.directory();}
        public Source open(String p)throws IOException{Doc d=resolve(p);check(d!=null&&!d.directory(),"Нет файла "+p);return d.open();}
        public Set<String> files(String folder)throws IOException{Doc d=resolve(folder);Set<String> r=new TreeSet<>();if(d!=null&&d.directory())for(Doc x:children(d).values())if(!x.directory())r.add(lower(x.name()));return r;}
        public String origin(){return label;}
    }
    public static class Tlk implements AutoCloseable{
        final Source s;final long count,start;
        public Tlk(Source s)throws IOException{this.s=s;try{byte[] b=s.read(0,20);check(ascii(cut(b,0,8)).equals("TLK V3.0"),"Не TLK");count=u32(b,12);start=u32(b,16);check(start>=20+count*40&&start<=s.size(),"TLK offset");}catch(Exception e){s.close();throw e;}}
        public Tlk(byte[] b)throws IOException{this(new Source(){public long size(){return b.length;}public byte[] read(long p,int n){return cut(b,p,n);}public void close(){}});}
        public String text(long ref){try{check(ref>=0&&ref<count,"StrRef вне TLK: "+ref);byte[] r=s.read(20+40*ref+28,8);long o=u32(r,0),n=u32(r,4);check(n<=4*1024*1024,"Строка TLK слишком длинная");return Binary.text(s.read(start+o,i(n)),CP);}catch(IOException e){throw new IllegalArgumentException("Ошибка TLK",e);}}
        public void close()throws IOException{s.close();}
    }
    public static final class Table{
        public final List<String> columns=new ArrayList<>(),labels=new ArrayList<>();final List<List<byte[]>> rows=new ArrayList<>();public final String digest;public final boolean zeroPool;
        public Table(byte[] d){digest=sha(d);
            if(ascii(cut(d,0,9)).equals("2DA V2.b\n")){
                int p=9,e=find(d,p,0);String[] c=ascii(cut(d,p,e-p)).split("\\t");columns.addAll(Arrays.asList(c));p=e+1;int n=i(u32(d,p));p+=4;check(n<=1000000&&n*(long)columns.size()<=10000000,"2DA dimensions");
                for(int j=0;j<n;j++){e=find(d,p,9);labels.add(text(cut(d,p,e-p),CP));p=e+1;}
                int count=n*columns.size();range(p,count*2L+2,d.length);int at=p;p+=2*count;int len=u16(d,p);p+=2;zeroPool=len==0&&p<d.length;if(zeroPool){len=d.length-p;check(len<=65535&&d[d.length-1]==0,"Неверный нулевой 2DA пул");}
                range(p,len,d.length);check(p+len==d.length,"Лишние 2DA байты");byte[] pool=cut(d,p,len);Map<Integer,byte[]> memo=new HashMap<>();for(int j=0;j<n;j++){List<byte[]> r=new ArrayList<>();for(int k=0;k<columns.size();k++){int off=u16(d,at+2*(j*columns.size()+k));check(off<len,"2DA offset вне пула");r.add(memo.computeIfAbsent(off,x->cut(pool,x,find(pool,x,0)-x)));}rows.add(r);}
            }else{
                zeroPool=false;String[] ls=text(d,CP).split("\\r?\\n");check(ls[0].trim().equals("2DA V2.0"),"Не 2DA");int j=1;while(j<ls.length&&ls[j].trim().isEmpty())j++;String def="****";if(j<ls.length&&ls[j].trim().toUpperCase(Locale.ROOT).startsWith("DEFAULT:")){def=ls[j++].substring(ls[j-1].indexOf(':')+1).trim();while(j<ls.length&&ls[j].trim().isEmpty())j++;}check(j<ls.length,"Нет столбцов 2DA");columns.addAll(tokens(ls[j++]));
                for(;j<ls.length;j++){if(ls[j].trim().isEmpty())continue;List<String> t=tokens(ls[j]);labels.add(t.remove(0));check(t.size()<=columns.size(),"Лишние ячейки 2DA");List<byte[]> r=new ArrayList<>();for(int k=0;k<columns.size();k++)r.add(encode(k<t.size()?t.get(k):def,CP));rows.add(r);}
            }
            Set<String> c=new HashSet<>();for(String s:columns)check(s.matches("[!-~]+")&&c.add(lower(s)),"Дубликат/плохой столбец");
        }
        static int find(byte[] d,int p,int x){for(int j=p;j<d.length;j++)if((d[j]&255)==x)return j;throw new IllegalArgumentException("Нет терминатора 2DA");}
        static List<String> tokens(String s){List<String> out=new ArrayList<>();int p=0;while(p<s.length()){while(p<s.length()&&Character.isWhitespace(s.charAt(p)))p++;if(p==s.length())break;int from=p;if(s.charAt(p)=='"'){int e=s.indexOf('"',p+1);check(e>=0,"Кавычка 2DA");out.add(s.substring(p+1,e));p=e+1;check(p==s.length()||Character.isWhitespace(s.charAt(p)),"Кавычка 2DA");}else{while(p<s.length()&&!Character.isWhitespace(s.charAt(p)))p++;out.add(s.substring(from,p));}}return out;}
        public int count(){return rows.size();}
        public byte[] raw(int id,String c){check(id>=0&&id<rows.size(),"ID вне таблицы");for(int j=0;j<columns.size();j++)if(columns.get(j).equalsIgnoreCase(c))return rows.get(id).get(j).clone();return null;}
        public String cell(int id,String c){byte[] b=raw(id,c);return b==null?null:text(b,CP);}
        public String label(int id){return labels.get(id);}
    }
    public record Row(int id,String label,String title,boolean available){}
    public record Item(String resref,String title,String origin,boolean ready,String error,String token){}
    record Key(int bif,int index,int type){}
    record Location(Layer layer,String path){}
    final List<Layer> layers;final Map<String,Key> key=new TreeMap<>();final List<String> bifNames=new ArrayList<>();final Map<String,Location> over=new TreeMap<>();
    final Map<Integer,Bif> bifs=new HashMap<>();final Map<String,Table> tables=new HashMap<>();
    record Bif(Source source,byte[] table,long limit){}
    public Resources(List<Layer> layers)throws IOException{this.layers=new ArrayList<>(layers);try{readKey();}catch(Exception e){close();throw e;}}
    Location locate(String p)throws IOException{for(int j=layers.size()-1;j>=0;j--)if(layers.get(j).has(p))return new Location(layers.get(j),p);return null;}
    public Source asset(String path)throws IOException{Location l=locate(path);check(l!=null,"Не найден "+path);return l.layer.open(l.path);}
    void readKey()throws IOException{
        try(Source s=asset("chitin.key")){byte[] h=s.read(0,64);check(ascii(cut(h,0,8)).equals("KEY V1  "),"Не chitin.key KOTOR");int nb=i(u32(h,8)),nk=i(u32(h,12));long fo=u32(h,16),ko=u32(h,20);check(nb<=4096&&nk<=1000000&&fo>=64&&ko>=64&&(fo+12L*nb<=ko||ko+22L*nk<=fo),"KEY таблицы");byte[] fs=s.read(fo,12*nb),ks=s.read(ko,22*nk);
            for(int j=0;j<nb;j++){long p=u32(fs,j*12+4);int len=u16(fs,j*12+8);check(len>0&&len<=4096,"KEY имя BIF");bifNames.add(path(zero(s.read(p,len))));}
            for(int j=0;j<nk;j++){int p=22*j;String name=resref(zero(cut(ks,p,16)));int type=u16(ks,p+16);long rid=u32(ks,p+18);int b=i(rid>>20);check(b<nb,"KEY индекс BIF");check(key.put(name+":"+type,new Key(b,(int)(rid&0xfffff),type))==null,"KEY дубликат");}}
        for(Layer l:layers)for(String n:l.files("override")){int p=n.lastIndexOf('.');if(p<=0)continue;int type=n.endsWith(".uti")?2025:n.endsWith(".2da")?2017:-1;if(type<0)continue;String r;try{r=resref(n.substring(0,p));}catch(Exception e){continue;}over.put(r+":"+type,new Location(l,"override/"+n));}
    }
    public Set<String> utiNames(){TreeSet<String> a=new TreeSet<>();for(String k:key.keySet())if(k.endsWith(":2025"))a.add(k.substring(0,k.indexOf(':')));for(String k:over.keySet())if(k.endsWith(":2025"))a.add(k.substring(0,k.indexOf(':')));return a;}
    Bif bif(int b)throws IOException{Bif f=bifs.get(b);if(f!=null)return f;Source s=asset(bifNames.get(b));try{byte[] h=s.read(0,20);check(ascii(cut(h,0,8)).equals("BIFFV1  ")&&u32(h,12)==0,"Неподдерживаемый BIF");int n=i(u32(h,8));long p=u32(h,16);check(n<=1048576&&p>=20,"BIF таблица");f=new Bif(s,s.read(p,n*16),p+16L*n);bifs.put(b,f);return f;}catch(Exception e){s.close();throw e;}}
    public byte[] read(String r,int t)throws IOException{
        String k=resref(r)+":"+t;Location o=over.get(k);if(o!=null){try(Source s=o.layer.open(o.path)){return s.all(128*1024*1024);}}
        Key a=key.get(k);check(a!=null,"Нет игрового ресурса "+r);Bif f=bif(a.bif);int p=16*a.index;range(p,16,f.table.length);check((u32(f.table,p)&0xfffff)==a.index&&u32(f.table,p+12)==t,"BIF id/type mismatch");long off=u32(f.table,p+4),len=u32(f.table,p+8);check(off>=f.limit&&len<=128*1024*1024,"BIF payload");return f.source.read(off,i(len));
    }
    public String origin(String r,int t){String k=resref(r)+":"+t;Location o=over.get(k);if(o!=null)return o.layer.origin()+" / override";Key a=key.get(k);return a==null?"не найден":bifNames.get(a.bif);}
    public Table table(String name)throws IOException{Table t=tables.get(name);if(t==null){t=new Table(read(name,2017));tables.put(name,t);}return t;}
    public Tlk tlk(boolean female)throws IOException{try(Source s=asset(female?"dialogf.tlk":"dialog.tlk")){return new Tlk(s.all(64*1024*1024));}}
    public static boolean valid(String s){return s!=null&&!s.isEmpty()&&!s.equals("****");}
    public Row row(String name,int id,Tlk tlk)throws IOException{
        Table t=table(name);String l=t.cell(id,name.equals("portraits")?"baseresref":"label"),r=t.cell(id,"name");if(name.equals("appearance")&&!valid(r))r=t.cell(id,"string_ref");boolean ok=valid(l)||(name.equals("skills")&&valid(r)&&r.matches("[0-9]+"));String title=valid(l)?l:"ID "+id;
        if(tlk!=null&&valid(r)&&r.matches("[0-9]+"))try{String n=tlk.text(Long.parseLong(r));if(!n.isEmpty())title=n;}catch(Exception ignored){}
        return new Row(id,l,title,ok);
    }
    public List<Row> rows(String name,Tlk tlk)throws IOException{List<Row> r=new ArrayList<>();for(int j=0;j<table(name).count();j++)r.add(row(name,j,tlk));return r;}
    public static byte[] utiBytes(byte[] raw)throws IOException{
        if(raw.length>=10&&ascii(cut(raw,0,10)).equals("_ASPRCOMP_")){try(InflaterInputStream in=new InflaterInputStream(new ByteArrayInputStream(raw,10,raw.length-10))){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[16384];int n;while((n=in.read(buf))>=0){check(b.size()+n<=16*1024*1024,"UTI слишком большой");b.write(buf,0,n);}return b.toByteArray();}}check(raw.length<=16*1024*1024,"UTI слишком большой");return raw;
    }
    public Item describeItem(String r,Tlk tlk,boolean female){
        try{byte[] raw=read(r,2025);Gff g=Gff.parse(utiBytes(raw));check(g.sig.equals("UTI V3.2"),"Не UTI");Gff.Field tr=g.root.maybe("TemplateResRef");if(tr!=null){byte[] b=tr.bytes();check(resref(ascii(cut(b,1,b[0]&255))).equals(r),"TemplateResRef не совпадает");}int base=i(g.root.num("BaseItem",-1));check(base<table("baseitems").count(),"BaseItem отсутствует");Gff.Loc loc=Gff.Loc.parse(g.root.f("LocalizedName",12).bytes());check(loc.ref==0xffffffffL||tlk!=null,"Не подключён действующий TLK");String n=loc.resolve(tlk,female);return new Item(r,n.isEmpty()?r:n,origin(r,2025),true,"",sha(raw));}catch(Exception e){return new Item(r,r,origin(r,2025),false,e.getMessage(),"");}
    }
    public void close()throws IOException{for(Bif b:bifs.values())try{b.source.close();}catch(Exception ignored){}for(Layer l:layers)try{l.close();}catch(Exception ignored){}}
}
