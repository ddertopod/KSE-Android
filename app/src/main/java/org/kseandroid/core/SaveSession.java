package org.kseandroid.core;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static org.kseandroid.core.Binary.*;
import org.kseandroid.core.Gff.*;
import org.kseandroid.core.Storage.Doc;
public final class SaveSession {
    public static final Set<String> REQUIRED=Set.of("savegame.sav","savenfo.res","partytable.res","globalvars.res");
    final Doc source;final Map<String,byte[]> originals;final Map<String,String> names;
    byte[] save,party;final List<String> journal=new ArrayList<>();final Map<String,String> resourceHashes=new LinkedHashMap<>();
    public record InventoryItem(int index,String token,String tag,String name,int quantity,boolean plot,int base){}
    public record Character(String who,String token,String name,Gff.Node node,int level){}
    public record Slot(String title,Doc doc){}
    record Located(Node c,Gff g,String key,Erf nested){}
    public SaveSession(Doc d)throws IOException{
        source=d;names=new TreeMap<>();originals=snapshot(d,names);save=originals.get("savegame.sav");party=originals.get("partytable.res");
        Erf a=new Erf(save);check(Gff.parse(a.get("inventory:0")).sig.equals("INV V3.2"),"Не инвентарь KOTOR 1");check(Gff.parse(party).sig.equals("PT  V3.2"),"Не PARTYTABLE");Gff.parse(originals.get("savenfo.res"));
    }
    static Map<String,byte[]> snapshot(Doc d,Map<String,String> names)throws IOException{
        Map<String,byte[]> m=new TreeMap<>();long total=0;for(Doc f:d.children()){check(!f.directory(),"Неожиданная папка в слоте");Storage.safeName(f.name());String n=lower(f.name());check(!m.containsKey(n),"Дубликат имени");byte[] b=f.bytes(96*1024*1024);total+=b.length;check(total<=128*1024*1024,"Сохранение превышает лимит 128 МБ");m.put(n,b);if(names!=null)names.put(n,f.name());}
        check(m.keySet().containsAll(REQUIRED),"Неполный слот KOTOR");return m;
    }
    public static List<Slot> slots(Doc saves)throws IOException{List<Slot> out=new ArrayList<>();for(Doc s:saves.children())if(s.directory()&&!s.name().startsWith(".kse-stage-")){Set<String> n=new HashSet<>();for(Doc x:s.children())if(!x.directory())n.add(lower(x.name()));if(n.containsAll(REQUIRED))out.add(new Slot(s.name(),s));}out.sort(Comparator.comparing(Slot::title).reversed());return out;}
    public List<String> changes(){return Collections.unmodifiableList(journal);}
    public boolean dirty(){return !Arrays.equals(save,originals.get("savegame.sav"))||!Arrays.equals(party,originals.get("partytable.res"));}
    public void reset(){save=originals.get("savegame.sav");party=originals.get("partytable.res");journal.clear();resourceHashes.clear();}
    public Map<String,byte[]> result(){Map<String,byte[]> out=new TreeMap<>(originals);out.put("savegame.sav",save);out.put("partytable.res",party);return out;}
    public void verifyOriginal()throws IOException{Map<String,byte[]> now=snapshot(source,null);check(equal(originals,now),"Исходный сейв изменился. Закройте игру и откройте сохранение заново.");}
    static boolean equal(Map<String,byte[]> a,Map<String,byte[]> b){if(!a.keySet().equals(b.keySet()))return false;for(String k:a.keySet())if(!Arrays.equals(a.get(k),b.get(k)))return false;return true;}
    Gff inv(){return Gff.parse(new Erf(save).get("inventory:0"));}
    String loc(Node n,String field,Resources.Tlk tlk,boolean female){try{return Gff.Loc.parse(n.f(field,12).bytes()).resolve(tlk,female);}catch(Exception e){return "⚠ "+field;}}
    public List<InventoryItem> inventory(Resources.Tlk tlk,boolean female){
        List<InventoryItem> out=new ArrayList<>();List<Node> items=inv().root.list("ItemList");for(int j=0;j<items.size();j++){Node n=items.get(j);String tag=n.tag();String title=loc(n,"LocalizedName",tlk,female);out.add(new InventoryItem(j,n.token(),tag,title.isEmpty()?tag:title,i(n.num("StackSize",2)),n.num("Plot",0)!=0,i(n.num("BaseItem",-1))));}return out;
    }
    static Node select(List<Node> items,int idx,String token,boolean protect){check(idx>=0&&idx<items.size(),"Устаревший индекс");Node n=items.get(idx);check(n.token().equals(token),"Предмет изменился");if(protect){check(n.num("Plot",0)==0,"Квестовый предмет защищён");check(n.num("DELETING",0)==0,"Предмет помечен на удаление");}return n;}
    void installInv(Gff g,String message){save=new Erf(save).replace("inventory:0",g.verified());journal.add(message);}
    void pin(Resources r,String name,int t)throws IOException{check(r!=null,"Подключите ресурсы игры");String k=name+":"+t;String h=sha(r.read(name,t));if(t==2017)check(h.equals(r.table(name).digest),"Игровая таблица изменилась");String old=resourceHashes.get(k);check(old==null||old.equals(h),"Игровые файлы изменились. Отмените изменения и загрузите заново.");resourceHashes.put(k,h);}
    public void verifyResources(Resources r)throws IOException{for(Map.Entry<String,String> e:resourceHashes.entrySet()){int j=e.getKey().lastIndexOf(':');check(r!=null,"Подключите ресурсы игры");check(sha(r.read(e.getKey().substring(0,j),Integer.parseInt(e.getKey().substring(j+1)))).equals(e.getValue()),"Игровой ресурс изменился: "+e.getKey());}}
    void stack(Resources r,int base,int qty)throws IOException{if(qty==1)return;check(r!=null,"Для увеличения стека нужны игровые файлы");String s=r.table("baseitems").cell(base,"stacking");check(s!=null&&s.matches("[0-9]+")&&Long.parseLong(s)>=qty,"Лимит стека baseitems.2da");pin(r,"baseitems",2017);}
    public void quantity(int idx,String token,int qty,Resources r)throws IOException{
        check(qty>=1&&qty<=65535,"Количество 1..65535");Gff g=inv();Node n=select(g.root.list("ItemList"),idx,token,true);int previous=i(n.num("StackSize",2));if(qty>previous)stack(r,i(n.num("BaseItem",-1)),qty);n.f("StackSize",2).set(qty);if(qty!=previous)installInv(g,n.tag()+": "+previous+" → "+qty);
    }
    public void remove(int idx,String token){Gff g=inv();List<Node> l=g.root.list("ItemList");Node n=select(l,idx,token,true);l.remove(idx);installInv(g,"Удаление: "+n.tag());}
    static Field copy(Node n,String l,int t){return n.f(l,t).copy();}
    public void add(String ref,int qty,Resources r,Resources.Tlk tlk,boolean female)throws IOException{
        check(qty>=1&&qty<=65535&&r!=null,"Количество/ресурсы");ref=resref(ref);byte[] raw=r.read(ref,2025);Gff u=Gff.parse(Resources.utiBytes(raw));check(u.sig.equals("UTI V3.2"),"Не UTI");Node n=u.root;
        Field tr=n.maybe("TemplateResRef");if(tr!=null){byte[] b=tr.bytes();check(resref(ascii(cut(b,1,b[0]&255))).equals(ref),"TemplateResRef не совпадает");}
        Set<String> template=Set.of("TemplateResRef","Comment","PaletteID","BaseItem","Tag","Description","DescIdentified","LocalizedName","StackSize","Stolen","ModelVariation","BodyVariation","TextureVar","Charges","MaxCharges","Cost","AddCost","Plot","PropertiesList","Identified");
        for(Field f:n.fields)check(template.contains(f.label),"Неподдерживаемое поле UTI: "+f.label);
        int base=i(n.num("BaseItem",-1));check(base<r.table("baseitems").count(),"BaseItem отсутствует");check(n.num("Plot",0)==0,"Квестовый предмет защищён");stack(r,base,qty);check(!n.tag().isEmpty(),"Пустой Tag");
        List<Field> fields=new ArrayList<>();fields.add(copy(n,"BaseItem",-1));fields.add(copy(n,"Tag",10));fields.add(Gff.number("Identified",0,1));
        for(String l:Arrays.asList("Description","DescIdentified","LocalizedName")){Field f=copy(n,l,12);Gff.Loc loc=Gff.Loc.parse(f.bytes());check(loc.ref==0xffffffffL||tlk!=null,"Для предмета требуется действующий TLK");loc.resolve(tlk,female);fields.add(f);}
        fields.add(Gff.number("StackSize",2,qty));fields.add(copy(n,"Stolen",0));fields.add(Gff.number("Upgrades",4,0));fields.add(Gff.number("Dropable",0,1));fields.add(Gff.number("Pickpocketable",0,1));
        fields.add(n.maybe("ModelVariation")==null?Gff.number("ModelVariation",0,1):copy(n,"ModelVariation",0));
        for(String l:Arrays.asList("BodyVariation","TextureVar"))if(n.maybe(l)!=null)fields.add(copy(n,l,0));
        fields.add(copy(n,"Charges",0));fields.add(Gff.number("MaxCharges",0,n.maybe("MaxCharges")==null?n.num("Charges",0):n.num("MaxCharges",0)));
        fields.add(copy(n,"Cost",4));fields.add(copy(n,"AddCost",4));fields.add(copy(n,"Plot",0));fields.add(copy(n,"PropertiesList",15));
        for(String l:Arrays.asList("XPosition","YPosition","ZPosition","XOrientation","YOrientation","ZOrientation"))fields.add(new Field(l,8,le(0)));
        fields.add(Gff.number("NonEquippable",0,0));fields.add(Gff.number("NewItem",0,1));fields.add(Gff.number("DELETING",0,0));
        pin(r,"baseitems",2017);pin(r,ref,2025);check(sha(raw).equals(resourceHashes.get(ref+":2025")),"UTI изменился");
        Gff g=inv();g.root.list("ItemList").add(new Node(0,fields));installInv(g,"Добавлен "+ref+" × "+qty);
    }
    Located locate(String who){
        Erf a=new Erf(save);
        if(who.equals("player")){
            byte[] f=Gff.parse(originals.get("savenfo.res")).root.f("LASTMODULE",10).bytes();String last=resref(ascii(cut(f,4,u32(f,0))));String k=last+":2057";Erf nested=new Erf(a.get(k));Gff g=Gff.parse(nested.get("module:2014"));check(g.sig.equals("IFO V3.2"),"Не IFO");List<Node> p=g.root.list("Mod_PlayerList");check(p.size()==1,"Неоднозначный игрок");return new Located(p.get(0),g,k,nested);
        }check(who.matches("availnpc[0-8]"),"NPC id");String k=who+":2027";Gff g=Gff.parse(a.get(k));check(g.sig.equals("UTC V3.2"),"Не UTC");return new Located(g.root,g,k,null);
    }
    public List<Character> characters(Resources.Tlk tlk,boolean female){List<String> whos=new ArrayList<>();whos.add("player");for(String k:new Erf(save).keys())if(k.matches("availnpc[0-8]:2027"))whos.add(k.substring(0,k.indexOf(':')));List<Character> out=new ArrayList<>();for(String who:whos){Located a=locate(who);int level=0;for(Node c:a.c.list("ClassList"))level+=c.num("ClassLevel",3);String n=loc(a.c,"FirstName",tlk,female);out.add(new Character(who,a.c.token(),n.isEmpty()?who:n,a.c,level));}return out;}
    Located who(String who,String token){Located a=locate(who);check(a.c.token().equals(token),"Устаревшие данные персонажа");return a;}
    void install(Located a,String message){byte[] p=a.g.verified();if(a.nested!=null)p=a.nested.replace("module:2014",p);save=new Erf(save).replace(a.key,p);journal.add(message);}
    static boolean scalarAllowed(String k){return Set.of("Str","Dex","Int","Wis","Con","Cha","GoodEvil","Experience","SkillPoints","HitPoints","MaxHitPoints","ForcePoints","MaxForcePoints","Min1HP","Appearance_Type","PortraitId").contains(k);}
    static void bounded(long n,long lo,long hi){check(n>=lo&&n<=hi,"Допустимый диапазон: "+lo+"–"+hi);}
    public void traits(String who,String token,Map<String,Long> changes,Resources r)throws IOException{
        Located a=who(who,token);Node n=a.c;StringBuilder msg=new StringBuilder(who);
        for(Map.Entry<String,Long> e:changes.entrySet()){
            String k=e.getKey();long v=e.getValue();check(scalarAllowed(k),"Неподдерживаемое поле");int t;
            switch(k){case "Str":case "Dex":case "Int":case "Wis":case "Con":case "Cha":bounded(v,1,255);t=0;break;case "GoodEvil":bounded(v,0,100);t=0;break;case "Min1HP":bounded(v,0,1);t=0;break;case "Experience":bounded(v,0,Integer.MAX_VALUE);t=4;break;case "SkillPoints":bounded(v,0,65535);t=2;break;case "HitPoints":case "MaxHitPoints":bounded(v,1,32767);t=3;break;case "ForcePoints":case "MaxForcePoints":bounded(v,0,32767);t=3;break;case "Appearance_Type":case "PortraitId":bounded(v,0,65535);t=2;String table=k.equals("Appearance_Type")?"appearance":"portraits";check(r!=null&&r.row(table,i(v),null).available(),"Нет строки в действующей таблице");pin(r,table,2017);break;default:throw new IllegalArgumentException("Поле");}
            Field f=n.f(k,t);if(f.number()!=v){msg.append(" · ").append(k).append(": ").append(f.number()).append(" → ").append(v);f.set(v);}
            if(k.equals("HitPoints"))n.f("CurrentHitPoints",3).set(v);if(k.equals("ForcePoints"))n.f("CurrentForce",3).set(v);
        }
        if(changes.containsKey("HitPoints")||changes.containsKey("MaxHitPoints"))check(n.num("HitPoints",3)<=n.num("MaxHitPoints",3)&&n.num("CurrentHitPoints",3)<=n.num("MaxHitPoints",3),"HP выше максимума");
        if(changes.containsKey("ForcePoints")||changes.containsKey("MaxForcePoints"))check(n.num("ForcePoints",3)<=n.num("MaxForcePoints",3)&&n.num("CurrentForce",3)<=n.num("MaxForcePoints",3),"FP выше максимума");
        if(!n.token().equals(token))install(a,msg.toString());
    }
    public void renamePlayer(String token,String name,boolean female){
        byte[] b=encode(name,CP);check(b.length>0&&b.length<=64&&!name.matches(".*[\\x00-\\x1f].*"),"Имя 1–64 байта CP1251");
        Located a=who("player",token);Field f=a.c.f("FirstName",12),mirror=a.c.f("Mod_FirstName",12);check(Arrays.equals(f.bytes(),mirror.bytes()),"Копии имени не совпадают");Gff.Loc loc=Gff.Loc.parse(f.bytes());check(loc.ref==0xffffffffL,"Имя в TLK");
        long id=female?1:0;if(!loc.strings.containsKey(id)){if(loc.strings.containsKey(0L))id=0;else if(!loc.strings.isEmpty())id=loc.strings.keySet().iterator().next();}loc.strings.put(id,b);f.value=loc.encode();mirror.value=f.bytes().clone();install(a,"Имя героя → "+name);
    }
    public void skill(String who,String token,int id,int rank,Resources r)throws IOException{bounded(rank,0,255);Located a=who(who,token);check(id>=0&&id<a.c.list("SkillList").size(),"Навык");check(r!=null&&r.row("skills",id,null).available(),"Навык отсутствует в текущих ресурсах");pin(r,"skills",2017);a.c.list("SkillList").get(id).f("Rank",0).set(rank);install(a,who+" · навык "+id+" → "+rank);}
    static void editIds(List<Node> l,String field,int id,boolean add,int sid){bounded(id,0,65535);int found=-1;for(int j=0;j<l.size();j++)if(l.get(j).num(field,2)==id){check(found==-1,"Дубликат ID");found=j;}if(add){check(found<0,"Уже имеется");l.add(new Node(sid,new ArrayList<>(Collections.singletonList(Gff.number(field,2,id)))));}else{check(found>=0,"Не найдено");l.remove(found);}}
    public void feat(String who,String token,int id,boolean add,Resources r)throws IOException{
        Located a=who(who,token);if(add){check(r!=null&&r.row("feat",id,null).available(),"Талант отсутствует");pin(r,"feat",2017);}else if(a.c.maybe("LvlStatList")!=null)for(Node lv:a.c.list("LvlStatList"))if(lv.maybe("FeatList")!=null)for(Node f:lv.list("FeatList"))check(f.num("Feat",2)!=id,"Талант в истории уровня");
        editIds(a.c.list("FeatList"),"Feat",id,add,1);install(a,who+" · талант "+id+(add?" добавлен":" удалён"));
    }
    public void power(String who,String token,int ci,int id,boolean add,Resources r)throws IOException{
        Located a=who(who,token);List<Node> cls=a.c.list("ClassList");check(ci>=0&&ci<cls.size(),"Класс");Node c=cls.get(ci);check(r!=null&&Resources.valid(r.table("classes").cell(i(c.num("Class",5)),"spellgaintable")),"Не класс Силы");pin(r,"classes",2017);if(add){check(r.row("spells",id,null).available(),"Сила отсутствует");pin(r,"spells",2017);}editIds(c.list("KnownList0"),"Spell",id,add,3);install(a,who+" · сила "+id+(add?" добавлена":" удалена"));
    }
    public void classEdit(String who,String token,int ci,Integer id,Integer level,Resources r)throws IOException{
        Located a=who(who,token);List<Node> cls=a.c.list("ClassList");check(ci>=0&&ci<cls.size()&&r!=null,"Класс/ресурсы");Node c=cls.get(ci);int old=i(c.num("Class",5));check(r.row("classes",old,null).available(),"Класс отсутствует");pin(r,"classes",2017);
        List<Node> hist=a.c.maybe("LvlStatList")==null?Collections.emptyList():a.c.list("LvlStatList");
        if(level!=null){bounded(level,1,20);check(hist.isEmpty()||level==c.num("ClassLevel",3),"История уровня: повышайте уровень в игре через XP");c.f("ClassLevel",3).set(level);}
        if(id!=null){bounded(id,0,255);check(r.row("classes",id,null).available(),"Класс отсутствует");Resources.Table t=r.table("classes");String x=t.cell(old,"spellgaintable"),y=t.cell(id,"spellgaintable");check(x!=null&&y!=null&&Resources.valid(x)==Resources.valid(y),"Переход джедай↔не-джедай пока запрещён");
            for(int j=0;j<cls.size();j++)if(j!=ci)check(cls.get(j).num("Class",5)!=id,"Класс уже есть");
            if(!hist.isEmpty()){Map<Long,Integer> n=new HashMap<>();for(Node h:hist)n.merge(h.num("LvlStatClass",0),1,Integer::sum);int sum=0;for(Node cc:cls){int l=i(cc.num("ClassLevel",3));sum+=l;check(n.getOrDefault(cc.num("Class",5),0)==l,"История не согласована");}check(sum==hist.size(),"История не согласована");for(Node h:hist)if(h.num("LvlStatClass",0)==old)h.f("LvlStatClass",0).set(id);}
            c.f("Class",5).set(id);}
        int sum=0;for(Node x:cls)sum+=x.num("ClassLevel",3);check(sum<=20,"Лимит 20");if(!a.c.token().equals(token))install(a,who+" · класс/уровень изменён");
    }
    public Gff.Node party(){return Gff.parse(party).root;}
    public void partyEdit(String token,Long credits,Long xp){Gff g=Gff.parse(party);check(g.root.token().equals(token),"Партия изменилась");if(credits!=null){bounded(credits,0,Integer.MAX_VALUE);g.root.f("PT_GOLD",4).set(credits);}if(xp!=null){bounded(xp,0,Integer.MAX_VALUE);g.root.f("PT_XP_POOL",5).set(xp);}if(!g.root.token().equals(token)){party=g.verified();journal.add("Кредиты / общий опыт");}}
    public List<InventoryItem> equipment(String who,Resources.Tlk tlk,boolean female){Located a=locate(who);List<InventoryItem> out=new ArrayList<>();for(Node n:a.c.list("Equip_ItemList"))out.add(new InventoryItem(i(n.id),n.token(),n.tag(),loc(n,"LocalizedName",tlk,female),i(n.num("StackSize",2)),n.num("Plot",0)!=0,i(n.num("BaseItem",-1))));return out;}
    public void swap(int idx,String inventoryToken,String who,int slot,String equipmentToken,Resources r)throws IOException{
        check(Set.of(1,2,8,128,256,512,1024).contains(slot),"Пока только занятые неоружейные слоты");Gff g=inv();List<Node> il=g.root.list("ItemList");Node item=select(il,idx,inventoryToken,true);Located a=locate(who);List<Node> eq=a.c.list("Equip_ItemList");int j=-1;for(int k=0;k<eq.size();k++)if(eq.get(k).id==slot){check(j<0,"Дубликат слота");j=k;}check(j>=0,"Слот пуст");Node old=eq.get(j);check(old.token().equals(equipmentToken),"Снаряжение изменилось");
        check(old.num("Plot",0)==0&&item.num("StackSize",2)==1&&old.num("StackSize",2)==1&&item.num("NonEquippable",0)==0&&old.num("NonEquippable",0)==0,"Предмет не подходит");
        int base=i(item.num("BaseItem",-1));check(base==old.num("BaseItem",-1)&&r!=null,"Требуется одинаковый BaseItem");String mask=r.table("baseitems").cell(base,"equipableslots");check(mask!=null&&mask.matches("(?i)(0x[0-9a-f]+|[0-9]+)"),"Маска слота");long m=mask.toLowerCase(Locale.ROOT).startsWith("0x")?Long.parseLong(mask.substring(2),16):Long.parseLong(mask);check((m&slot)!=0,"Слот запрещён");pin(r,"baseitems",2017);
        check(item.maybe("ObjectId")==null,"Инвентарь ObjectId");Node in=item.copy(),out=old.copy();in.id=slot;in.fields.add(0,old.f("ObjectId",4).copy());out.id=0;out.fields.removeIf(f->f.label.equals("ObjectId"));eq.set(j,in);il.set(idx,out);
        byte[] p=a.g.verified();if(a.nested!=null)p=a.nested.replace("module:2014",p);byte[] d=new Erf(save).replace("inventory:0",g.verified());save=new Erf(d).replace(a.key,p);journal.add("Обмен: "+who+" / "+item.tag()+" ↔ "+old.tag());
    }
    public String nextName(Doc parent)throws IOException{int max=0;for(Doc d:parent.children())if(d.name().matches("[0-9]{6} - .*"))max=Math.max(max,Integer.parseInt(d.name().substring(0,6)));check(max<999999,"Лимит номеров");return String.format(Locale.ROOT,"%06d - Game%d",max+1,max);}
    public String publish(Doc parent,Resources r)throws IOException{
        check(dirty(),"Нет изменений");check(parent.canCreate(),"Провайдер не разрешил создание папок");verifyOriginal();verifyResources(r);String name=nextName(parent),stage=".kse-stage-"+UUID.randomUUID().toString();Doc d=null;boolean renameStarted=false;
        try{d=parent.createDir(stage);check(d.directory()&&d.name().equals(stage),"Провайдер изменил имя временной папки");check(d.canRename(),"Провайдер не поддерживает переименование папок. Используйте ZIP.");
            Map<String,byte[]> wanted=result();for(Map.Entry<String,byte[]> e:wanted.entrySet()){Doc f=d.createFile(names.get(e.getKey()));check(f.name().equals(names.get(e.getKey()))&&!f.directory(),"Провайдер изменил имя");f.write(e.getValue());check(Arrays.equals(f.bytes(96*1024*1024),e.getValue()),"Проверка файла не прошла");}
            check(equal(wanted,snapshot(d,null)),"Не совпало содержимое временного слота");verifyOriginal();verifyResources(r);check(parent.child(name)==null,"Номер слота занят");renameStarted=true;d=d.rename(name);check(d.name().equals(name)&&equal(wanted,snapshot(d,null)),"Проверка итоговой папки не прошла");return name;
        }catch(Exception e){if(renameStarted)throw new IOException("Переименование новой копии не подтверждено. Ничего не удалено; проверьте папки "+stage+" и "+name+". "+e.getMessage(),e);if(d!=null&&d.name().equals(stage))try{d.delete();}catch(Exception cleanup){throw new IOException("Не удалось удалить только временную копию "+d.name()+": "+e.getMessage(),cleanup);}throw e;}
    }
    public byte[] backupZip()throws IOException{verifyOriginal();byte[] z=zip(originals);verifyOriginal();return z;}
    public byte[] exportZip(Resources r)throws IOException{check(dirty(),"Нет изменений");verifyOriginal();verifyResources(r);byte[] z=zip(result());verifyOriginal();verifyResources(r);return z;}
    byte[] zip(Map<String,byte[]> wanted)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(b)){for(Map.Entry<String,byte[]> e:wanted.entrySet()){z.putNextEntry(new ZipEntry(names.get(e.getKey())));z.write(e.getValue());z.closeEntry();}}
        byte[] bytes=b.toByteArray();Map<String,byte[]> actual=new TreeMap<>();try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(bytes))){ZipEntry en;while((en=z.getNextEntry())!=null){check(!en.isDirectory(),"ZIP entry");ByteArrayOutputStream x=new ByteArrayOutputStream();byte[] buf=new byte[65536];int n;while((n=z.read(buf))>=0)x.write(buf,0,n);check(actual.put(lower(en.getName()),x.toByteArray())==null,"Дубликат ZIP");}}check(equal(actual,wanted),"ZIP проверка");return bytes;
    }
}
