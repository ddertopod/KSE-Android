import org.kseandroid.core.*;
import org.kseandroid.core.Gff.*;
import org.kseandroid.core.Storage.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.kseandroid.core.Binary.*;
public class CoreTest {
    static int count;
    static void ok(boolean v,String name){if(!v)throw new AssertionError(name);System.out.println("PASS "+(++count)+" "+name);}
    static void reject(Run r,String message)throws Exception{boolean failure=false;try{r.run();}catch(Exception expected){failure=true;}ok(failure,message);}
    interface Run{void run()throws Exception;}
    static File source,tlks,r4fixture,r5fixture,r4results,r5result,obbfixture,out,appearance;
    static SaveSession s()throws Exception{return new SaveSession(new LocalDoc(source));}
    static Resources res(File f)throws Exception{return new Resources(Collections.singletonList(new Resources.DirLayer(new LocalDoc(f),"test fixture")));}
    static SaveSession.Character chara(SaveSession s,String who,Resources.Tlk tlk){for(SaveSession.Character c:s.characters(tlk,false))if(c.who().equals(who))return c;throw new AssertionError("Missing "+who);}
    static void same(SaveSession a,File expected,String label)throws Exception{for(Map.Entry<String,byte[]> e:a.result().entrySet())ok(Arrays.equals(e.getValue(),Files.readAllBytes(new File(expected,e.getKey()).toPath())),label+" "+e.getKey()+" byte-for-byte vs Perl");}
    static void cloneSlot(File src,File dest)throws Exception{dest.mkdirs();for(File f:src.listFiles())Files.copy(f.toPath(),new File(dest,f.getName()).toPath());}
    public static void main(String[] args)throws Exception{
        source=new File(args[0]);tlks=new File(args[1]);r4fixture=new File(args[2]);r5fixture=new File(args[3]);r4results=new File(args[4]);r5result=new File(args[5]);obbfixture=new File(args[6]);appearance=new File(args[7]);out=new File(args[8]);out.mkdirs();
        Map<String,String> original=new TreeMap<>();for(File f:source.listFiles())original.put(f.getName(),sha(Files.readAllBytes(f.toPath())));
        try(Resources.Tlk male=new Resources.Tlk(Files.readAllBytes(new File(tlks,"dialog.tlk").toPath()));Resources.Tlk female=new Resources.Tlk(Files.readAllBytes(new File(tlks,"dialogf.tlk").toPath()));Resources r4=res(r4fixture);Resources r5=res(r5fixture)){
            SaveSession a=s();List<SaveSession.InventoryItem> list=a.inventory(male,false);
            ok(list.size()==136,"real inventory 136");
            ok(list.stream().filter(x->x.name().matches("(?s).*\\p{IsCyrillic}.*")).count()==132,"132 Cyrillic names");
            ok(list.stream().noneMatch(x->x.name().startsWith("⚠")),"all male names");
            ok(a.inventory(female,true).stream().noneMatch(x->x.name().startsWith("⚠")),"all female names");
            ok(a.characters(male,false).size()==7,"player and six companions");
            ok(chara(a,"availnpc0",male).name().equals("Бастила"),"real TLK Russian name");
            ok(a.party().num("PT_GOLD",4)==1254869,"actual credits");
            // Reproduce R4 reference operations and compare all five files.
            SaveSession.InventoryItem first=list.get(0);
            reject(()->a.quantity(0,"wrong",1,r4),"stale item token blocked");
            reject(()->a.quantity(0,first.token(),65536,r4),"quantity overflow blocked");
            reject(()->a.quantity(0,first.token(),3,null),"increase without baseitems blocked");
            SaveSession.InventoryItem plot=list.stream().filter(SaveSession.InventoryItem::plot).findFirst().orElseThrow();
            reject(()->a.remove(plot.index(),plot.token()),"quest removal blocked");
            a.quantity(0,first.token(),1,r4);same(a,new File(r4results,"quantity"),"quantity");
            SaveSession b=s();b.remove(0,first.token());same(b,new File(r4results,"remove"),"remove");
            SaveSession c=s();c.add("r4_test",3,r4,male,false);same(c,new File(r4results,"add"),"add");
            ok(c.inventory(male,false).get(136).name().equals("Ёжик — тест"),"embedded Russian new item");
            reject(()->c.add("r2_bad",1,r4,male,false),"broken override blocked");
            for(String who:new String[]{"player","availnpc0"}){
                SaveSession x=s();SaveSession.InventoryItem eq=x.equipment(who,male,false).stream().filter(e->e.index()==8).findFirst().orElseThrow();
                SaveSession.InventoryItem in=x.inventory(male,false).stream().filter(t->t.base()==eq.base()&&t.quantity()==1&&!t.plot()).findFirst().orElseThrow();
                x.swap(in.index(),in.token(),who,8,eq.token(),r4);same(x,new File(r4results,"swap_"+who),"swap "+who);
            }
            Resources.Table ap=new Resources.Table(Files.readAllBytes(appearance.toPath()));
            ok(ap.count()==568&&ap.zeroPool&&ap.columns.size()==80,"real nonstandard appearance.2da parsed");
            ByteArrayOutputStream cells=new ByteArrayOutputStream();for(int j=0;j<ap.count();j++)for(String k:ap.columns){byte[] v=ap.raw(j,k);w(cells,v.length);cells.writeBytes(v);}
            ok(sha(cells.toByteArray()).equals("aec5259501751e1978db85530b689f2a0ce38e2dd8ed2a9732d41feedd79e602"),"all 45440 real 2DA cells match R5 and Python");
            SaveSession p=s();String t=chara(p,"player",male).token();
            reject(()->p.traits("player",t,Map.of("Str",256L),r5),"attribute overflow");
            reject(()->p.traits("player",t,Map.of("Appearance_Type",999L),r5),"appearance out of range");
            reject(()->p.classEdit("player",t,0,null,3,r5),"player level history guarded");
            reject(()->p.classEdit("player",t,0,5,null,r5),"cross-caster guarded");
            reject(()->p.renamePlayer(t,"😀",false),"unencodable name guarded");
            p.renamePlayer(t,"Ёжик — герой",false);
            Map<String,Long> tr=new LinkedHashMap<>();String[] ks={"Str","Dex","GoodEvil","Experience","MaxHitPoints","HitPoints","MaxForcePoints","ForcePoints","SkillPoints","Appearance_Type","PortraitId"};long[] vs={18,22,80,45000,120,100,80,50,24,567,52};for(int i=0;i<ks.length;i++)tr.put(ks[i],vs[i]);
            p.traits("player",chara(p,"player",male).token(),tr,r5);
            p.skill("player",chara(p,"player",male).token(),0,17,r5);p.skill("player",chara(p,"player",male).token(),3,19,r5);
            p.feat("player",chara(p,"player",male).token(),250,true,r5);p.feat("player",chara(p,"player",male).token(),4,false,r5);
            p.classEdit("player",chara(p,"player",male).token(),0,1,null,r5);
            p.traits("availnpc0",chara(p,"availnpc0",male).token(),Map.of("Cha",21L,"Experience",42000L,"MaxForcePoints",110L,"ForcePoints",75L,"MaxHitPoints",100L,"HitPoints",90L),r5);
            p.classEdit("availnpc0",chara(p,"availnpc0",male).token(),0,4,9,r5);
            p.power("availnpc0",chara(p,"availnpc0",male).token(),0,250,true,r5);p.power("availnpc0",chara(p,"availnpc0",male).token(),0,6,false,r5);
            p.traits("availnpc2",chara(p,"availnpc2",male).token(),Map.of("Str",17L,"GoodEvil",65L),r5);
            p.partyEdit(p.party().token(),2000000L,45000L);
            same(p,r5result,"R5 batch");
            ok(chara(p,"player",male).name().equals("Ёжик — герой"),"CP1251 rename rereads");
            // provider-neutral new slot transaction, using LocalDoc stand-in.
            File parent=new File(out,"saves");File slot=new File(parent,"000072 - Game71");cloneSlot(source,slot);
            SaveSession pub=new SaveSession(new LocalDoc(slot));pub.partyEdit(pub.party().token(),222222L,null);
            String name=pub.publish(new LocalDoc(parent),null);
            ok(name.equals("000073 - Game72"),"new numbered slot");
            ok(new SaveSession(new LocalDoc(new File(parent,name))).party().num("PT_GOLD",4)==222222L,"published copy verified");
            ok(new SaveSession(new LocalDoc(slot)).party().num("PT_GOLD",4)==1254869,"source slot not overwritten");
            byte[] backup=pub.backupZip();try(ZipInputStream zin=new ZipInputStream(new ByteArrayInputStream(backup))){ZipEntry e;while((e=zin.getNextEntry())!=null){byte[] raw=zin.readAllBytes();ok(Arrays.equals(raw,Files.readAllBytes(new File(slot,e.getName()).toPath())),"original backup "+e.getName());}}
            byte[] zip=pub.exportZip(null);try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip))){int n=0;while(in.getNextEntry()!=null)n++;ok(n==5,"ZIP contains five verified members");}
            File staged=new File(out,"changed_source");cloneSlot(source,staged);SaveSession stale=new SaveSession(new LocalDoc(staged));stale.partyEdit(stale.party().token(),1L,null);Files.write(new File(staged,"screen.tga").toPath(),new byte[]{1});
            reject(()->stale.publish(new LocalDoc(parent),null),"source changed; publication blocked");
            ok(new LocalDoc(parent).children().size()==2,"no extra slot on failure");
            SaveSession changed=s();changed.traits("player",t,Map.of("Appearance_Type",567L),r5);byte[] originalTable=Files.readAllBytes(new File(r5fixture,"Override/appearance.2da").toPath());
            try{Files.write(new File(r5fixture,"Override/appearance.2da").toPath(),concat(originalTable,new byte[]{0}));try(Resources rr=res(r5fixture)){reject(()->changed.exportZip(rr),"changed active resource blocked");}}finally{Files.write(new File(r5fixture,"Override/appearance.2da").toPath(),originalTable);}
        }
        // R3-style compressed/stored OBB resources and loose override precedence.
        File obbdir=new File(obbfixture,"volume/Android/obb/com.aspyr.swkotor");
        File cache=new File(out,"cache");cache.mkdirs();
        ZipLayer main=new ZipLayer(new FileSource(new File(obbdir,"main.100.com.aspyr.swkotor.obb")),cache,"main",null);
        ZipLayer patch=new ZipLayer(new FileSource(new File(obbdir,"patch.100.com.aspyr.swkotor.obb")),cache,"patch",main.prefix());
        try(Resources r=new Resources(Arrays.asList(main,patch,new Resources.DirLayer(new LocalDoc(new File(obbfixture,"volume/Android/data/com.aspyr.swkotor/files")),"files")));Resources.Tlk tlk=r.tlk(false)){
            ok(r.utiNames().size()==9,"OBB KEY/BIF and override 9 UTI");
            ok(tlk.text(0).equals("Русский актуальный предмет"),"current loose TLK priority");
            ok(r.describeItem("r3_patch",tlk,false).title().equals("Мод поверх патча"),"external override priority");
            ok(r.describeItem("r2_alpha",tlk,false).ready(),"stored BIF UTI reads");
            ok(!r.describeItem("r2_bad",tlk,false).ready(),"corrupt override never falls back");
            ok(r.table("baseitems").cell(2,"itemclass").equals("custom"),"modded baseitems from files");
        }
        ok(cache.list().length==0,"OBB cache cleaned");
        for(File f:source.listFiles())ok(original.get(f.getName()).equals(sha(Files.readAllBytes(f.toPath()))),"original "+f.getName()+" unchanged");
        System.out.println("TOTAL "+count);
    }
}
