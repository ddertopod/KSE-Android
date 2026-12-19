package org.kseandroid.core;
import java.io.*;
import java.util.*;
import static org.kseandroid.core.Binary.*;

public final class Gff {
    public static final class Field {
        public final String label; public final int type; public Object value;
        public Field(String l,int t,Object v){label=l;type=t;value=v;}
        public byte[] bytes(){check(value instanceof byte[],"Не числовое/строковое поле "+label);return (byte[])value;}
        @SuppressWarnings("unchecked") public List<Node> list(){check(type==15,"Не список "+label);return (List<Node>)value;}
        public long number(){long v=u32(bytes(),0);switch(type){case 0:return v&255;case 1:return (byte)v;case 2:return v&65535;case 3:return (short)v;case 4:return v;case 5:return (int)v;default:throw new IllegalArgumentException("Не целое поле "+label);}}
        public void set(long v){check(type>=0&&type<=5,"Не целое поле");long min=type==1?-128:type==3?-32768:type==5?Integer.MIN_VALUE:0;long max=type==0?255:type==1?127:type==2?65535:type==3?32767:type==4?0xffffffffL:Integer.MAX_VALUE;check(v>=min&&v<=max,"Число вне диапазона "+label);value=le(v);}
        public Field copy(){if(type==14)return new Field(label,type,((Node)value).copy());if(type==15){List<Node> a=new ArrayList<>();for(Node n:list())a.add(n.copy());return new Field(label,type,a);}return new Field(label,type,bytes().clone());}
    }
    public static final class Node {
        public long id;public final List<Field> fields;
        public Node(long id,List<Field> fields){this.id=id;this.fields=fields;}
        public Field maybe(String l){Field out=null;for(Field f:fields)if(f.label.equals(l)){check(out==null,"Дублированное поле "+l);out=f;}return out;}
        public Field f(String l,int t){Field f=maybe(l);check(f!=null&&(t<0||t==f.type),"Неожиданное поле "+l);return f;}
        public long num(String l,int t){return f(l,t).number();}
        public List<Node> list(String l){return f(l,15).list();}
        public Node copy(){List<Field> a=new ArrayList<>();for(Field f:fields)a.add(f.copy());return new Node(id,a);}
        public String token(){return sha(new Gff("INV V3.2",this).encode());}
        public String tag(){byte[] b=f("Tag",10).bytes();return text(cut(b,4,u32(b,0)),CP);}
    }
    public final String sig;public final Node root;
    public Gff(String s,Node n){sig=s;root=n;}
    public static Gff parse(byte[] d){return new Parser(d).parse();}
    static final class Parser {
        final byte[] d;int so,sc,fo,fc,lo,lc,doo,dc,io,ic,lio,lic,budget=500000;boolean[] active;
        Parser(byte[] d){this.d=d;}
        Gff parse(){
            check(d.length>=56&&ascii(cut(d,4,4)).equals("V3.2"),"Неподдерживаемый GFF");
            so=i(u32(d,8));sc=i(u32(d,12));fo=i(u32(d,16));fc=i(u32(d,20));lo=i(u32(d,24));lc=i(u32(d,28));doo=i(u32(d,32));dc=i(u32(d,36));io=i(u32(d,40));ic=i(u32(d,44));lio=i(u32(d,48));lic=i(u32(d,52));
            check(sc>0&&sc<=100000&&fc<=400000&&lc<=400000,"Размер GFF");
            long[][] regions={{so,12L*sc},{fo,12L*fc},{lo,16L*lc},{doo,dc},{io,ic},{lio,lic}};
            Arrays.sort(regions,Comparator.comparingLong(x->x[0]));long end=56;
            for(long[] r:regions){range(r[0],r[1],d.length);if(r[1]>0){check(r[0]>=end,"Пересечение секций GFF");end=r[0]+r[1];}}
            active=new boolean[sc];return new Gff(ascii(cut(d,0,8)),node(0,0));
        }
        Node node(int ix,int depth){
            check(ix>=0&&ix<sc&&depth<128&&--budget>0&&!active[ix],"Цикл/лимит GFF");active[ix]=true;
            int p=so+ix*12;long id=u32(d,p),off=u32(d,p+4);int n=i(u32(d,p+8));check(n<=fc,"Количество полей");
            List<Field> a=new ArrayList<>();if(n>1)range(off,4L*n,ic);
            for(int j=0;j<n;j++){
                int fi=i(n==1?off:u32(d,io+i(off)+4*j));check(fi<fc,"Индекс поля");
                int fp=fo+12*fi,t=i(u32(d,fp)),li=i(u32(d,fp+4));long v=u32(d,fp+8);check(li<lc,"Индекс метки");
                String l=zero(cut(d,lo+li*16,16));check(l.matches("[ -~]{1,16}"),"Метка GFF");
                Object o;
                if(t<=5||t==8)o=le(v);
                else if(t==14)o=node(i(v),depth+1);
                else if(t==15){range(v,4,lic);int cnt=i(u32(d,lio+i(v)));range(v+4,4L*cnt,lic);check(cnt<=budget,"Слишком большой список");List<Node> ls=new ArrayList<>();for(int k=0;k<cnt;k++)ls.add(node(i(u32(d,lio+i(v)+4+4*k)),depth+1));o=ls;}
                else {long len;switch(t){case 6:case 7:case 9:case 18:len=8;break;case 16:len=16;break;case 17:len=12;break;case 10:case 12:case 13:range(v,4,dc);len=4+u32(d,doo+i(v));break;case 11:range(v,1,dc);len=1+(d[doo+i(v)]&255);check(len<=17,"ResRef длиннее 16");break;default:throw new IllegalArgumentException("Неподдерживаемый тип поля "+t);}
                    range(v,len,dc);o=cut(d,doo+v,len);if(t==12)Loc.parse((byte[])o);}
                a.add(new Field(l,t,o));
            }active[ix]=false;return new Node(id,a);
        }
    }
    public static final class Loc {
        public final long ref;public final LinkedHashMap<Long,byte[]> strings;
        public Loc(long r,LinkedHashMap<Long,byte[]> s){ref=r;strings=s;}
        public static Loc parse(byte[] b){check(b.length>=12&&u32(b,0)==b.length-4,"Размер LocString");long r=u32(b,4);int count=i(u32(b,8));check(count<=(b.length-12)/8,"Количество строк");int p=12;LinkedHashMap<Long,byte[]> m=new LinkedHashMap<>();for(int j=0;j<count;j++){long id=u32(b,p);int n=i(u32(b,p+4));p+=8;check(!m.containsKey(id),"Дублированный StringID");m.put(id,cut(b,p,n));p+=n;}check(p==b.length,"Лишние байты LocString");return new Loc(r,m);}
        public String resolve(Resources.Tlk tlk,boolean female){if(ref!=0xffffffffL){if(tlk!=null)return tlk.text(ref);return strings.isEmpty()?"StrRef "+ref:text(strings.values().iterator().next(),CP);}byte[] b=strings.get(female?1L:0L);if(b==null)b=strings.get(0L);if(b==null&&!strings.isEmpty())b=strings.values().iterator().next();return b==null?"":text(b,CP);}
        public byte[] encode(){ByteArrayOutputStream b=new ByteArrayOutputStream();w(b,ref);w(b,strings.size());for(Map.Entry<Long,byte[]> e:strings.entrySet()){w(b,e.getKey());w(b,e.getValue().length);b.writeBytes(e.getValue());}return concat(le(b.size()),b.toByteArray());}
    }
    public byte[] encode(){return new Writer().encode(this);}
    public byte[] verified(){byte[] d=encode();check(Arrays.equals(d,parse(d).encode()),"Проверка GFF не пройдена");return d;}
    static final class Writer {
        final List<byte[]> structs=new ArrayList<>(),fields=new ArrayList<>(),labels=new ArrayList<>();final Map<String,Integer> lm=new LinkedHashMap<>();
        final ByteArrayOutputStream data=new ByteArrayOutputStream(),fi=new ByteArrayOutputStream(),li=new ByteArrayOutputStream();
        int add(Node n){
            int ix=structs.size();structs.add(null);List<Integer> ids=new ArrayList<>();
            for(Field f:n.fields){int l=lm.computeIfAbsent(f.label,k->{int i=labels.size();byte[] b=f.label.getBytes(java.nio.charset.StandardCharsets.US_ASCII);check(b.length<=16,"Метка");labels.add(Arrays.copyOf(b,16));return i;});int a=fields.size();fields.add(null);ids.add(a);long p;
                if(f.type==14)p=add((Node)f.value);else if(f.type==15){List<Integer> c=new ArrayList<>();for(Node x:f.list())c.add(add(x));p=li.size();w(li,c.size());for(int x:c)w(li,x);}else if(f.type<=5||f.type==8)p=u32(f.bytes(),0);else{p=data.size();data.writeBytes(f.bytes());}
                fields.set(a,concat(le(f.type),le(l),le(p)));
            }long pos=ids.isEmpty()?0xffffffffL:ids.size()==1?ids.get(0):fi.size();if(ids.size()>1)for(int j:ids)w(fi,j);structs.set(ix,concat(le(n.id),le(pos),le(ids.size())));return ix;
        }
        byte[] join(List<byte[]> a){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] x:a)b.writeBytes(x);return b.toByteArray();}
        byte[] encode(Gff g){add(g.root);byte[][] a={join(structs),join(fields),join(labels),data.toByteArray(),fi.toByteArray(),li.toByteArray()};long[] counts={structs.size(),fields.size(),labels.size(),data.size(),fi.size(),li.size()};ByteArrayOutputStream h=new ByteArrayOutputStream();h.writeBytes(g.sig.getBytes(java.nio.charset.StandardCharsets.US_ASCII));long p=56;for(int j=0;j<6;j++){w(h,p);w(h,counts[j]);p+=a[j].length;}for(byte[] x:a)h.writeBytes(x);return h.toByteArray();}
    }
    public static Field number(String l,int t,long v){Field f=new Field(l,t,le(0));f.set(v);return f;}
}
