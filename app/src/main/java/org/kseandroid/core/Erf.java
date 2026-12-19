package org.kseandroid.core;
import java.util.*;
import static org.kseandroid.core.Binary.*;
public final class Erf {
    public final byte[] raw;final int n,kt,rt,lo,ls;
    final Map<String,Entry> map=new LinkedHashMap<>();
    record Entry(int id,int off,int len){}
    public Erf(byte[] d){
        raw=d;check(d.length>=160&&ascii(cut(d,0,8)).matches("(MOD |ERF |SAV )V1\\.0"),"Неподдерживаемый ERF");
        ls=i(u32(d,12));n=i(u32(d,16));lo=i(u32(d,20));kt=i(u32(d,24));rt=i(u32(d,28));check(n>0&&n<=100000,"Количество ресурсов ERF");
        range(kt,24L*n,d.length);range(rt,8L*n,d.length);
        List<long[]> rs=new ArrayList<>();rs.add(new long[]{0,160});rs.add(new long[]{kt,n*24L});rs.add(new long[]{rt,n*8L});if(ls>0)rs.add(new long[]{lo,ls});Set<Integer> ids=new HashSet<>();
        for(int j=0;j<n;j++){int p=kt+24*j;String name=resref(zero(cut(d,p,16)));int id=i(u32(d,p+16)),t=u16(d,p+20);check(id<n&&ids.add(id),"Дублирование ID ERF");int off=i(u32(d,rt+8*id)),len=i(u32(d,rt+8*id+4));range(off,len,d.length);if(len>0)rs.add(new long[]{off,len});check(map.put(name+":"+t,new Entry(id,off,len))==null,"Дублирование ресурса ERF");}
        rs.sort(Comparator.comparingLong(x->x[0]));long end=0;for(long[] r:rs){range(r[0],r[1],d.length);check(r[0]>=end,"Пересечение ERF");end=r[0]+r[1];}
    }
    public Set<String> keys(){return Collections.unmodifiableSet(map.keySet());}
    public byte[] get(String k){Entry e=map.get(lower(k));check(e!=null,"Ресурс не найден: "+k);return cut(raw,e.off,e.len);}
    public byte[] replace(String key,byte[] p){
        key=lower(key);Entry e=map.get(key);check(e!=null&&e.len>0,"Нет ресурса");check(kt+24L*n<=e.off&&rt+8L*n<=e.off&&(ls==0||lo+ls<=e.off),"Таблицы после ресурса");
        byte[] d=concat(cut(raw,0,e.off),p,cut(raw,e.off+e.len,raw.length-e.off-e.len));int delta=p.length-e.len;
        for(Entry a:map.values()){int o=a.off,z=a.len;if(a.id==e.id)z=p.length;else if(o>=e.off+e.len)o+=delta;put(d,rt+8*a.id,o);put(d,rt+8*a.id+4,z);}
        Erf out=new Erf(d);check(out.keys().equals(keys()),"Изменились ключи");for(String k:keys())check(Arrays.equals(out.get(k),k.equals(key)?p:get(k)),"Изменён чужой ресурс "+k);return d;
    }
}
