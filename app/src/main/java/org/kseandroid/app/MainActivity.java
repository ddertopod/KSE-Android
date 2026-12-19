package org.kseandroid.app;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import org.kseandroid.core.*;
import org.kseandroid.core.Gff.*;
import org.kseandroid.core.Storage.Doc;
import static org.kseandroid.core.Binary.*;

public final class MainActivity extends Activity {
    static final int BG=0xff111820,PANEL=0xff1c2933,LINE=0xff344750,FG=0xffe9f2f3,MUTED=0xff9aabb6,ACCENT=0xff83d8d0,RED=0xffffb3a6;
    static final int PICK_GAME=101,PICK_SAVES=102,PICK_BASE=103,PICK_MAIN=104,PICK_PATCH=105,EXPORT=106;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    GameAccess access;Resources resources;Resources.Tlk tlk;SaveSession session;Doc savesDir;String selectedSave="",connection="",resourcesStatus="",tlkStatus="";
    boolean female=false,busy=false;byte[] pendingZip;LinearLayout root,body,top;TextView status;String page="connection";
    List<Resources.Item> itemCatalog;String currentWho;
    record Connection(String files,String saves,String resources,String tlk){}
    record PickRow(int id,String title,String label){}
    record Rows(String table,String digest,List<PickRow> rows){}
    interface Task<T>{T run()throws Exception;}
    interface Edit{void run(Resources r)throws Exception;}
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){super.onCreate(b);access=new GameAccess(this);female=access.prefs.getBoolean("female",false);shell();showConnection();connect();}
    @Override public void onDestroy(){worker.submit(()->{if(tlk!=null)try{tlk.close();}catch(Exception ignored){}if(resources!=null)try{resources.close();}catch(Exception ignored){}});worker.shutdown();super.onDestroy();}
    void shell(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,in)->{android.graphics.Insets x=in.getInsets(WindowInsets.Type.systemBars());v.setPadding(x.left,x.top,x.right,x.bottom);return in;});
        setContentView(root);root.requestApplyInsets();
        top=new LinearLayout(this);top.setOrientation(LinearLayout.VERTICAL);top.setPadding(dp(16),dp(12),dp(16),dp(6));root.addView(top);
        TextView h=text("KSE Android",24,true,FG);top.addView(h);status=text("KOTOR 1  ·  Подключение",13,false,MUTED);top.addView(status);
        HorizontalScrollView nav=new HorizontalScrollView(this);nav.setHorizontalScrollBarEnabled(false);LinearLayout row=new LinearLayout(this);row.setPadding(dp(8),0,dp(8),dp(6));nav.addView(row);
        for(String s:new String[]{"Игра","Сейвы","Герои","Инвентарь","Запись"}){Button b=button(s,()->{if(busy)return;switch(s){case "Игра":showConnection();break;case "Сейвы":showSlots();break;case "Герои":showCharacters();break;case "Инвентарь":showInventory();break;case "Запись":showReview();break;}});row.addView(b,new LinearLayout.LayoutParams(-2,dp(44)));}
        root.addView(nav);ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(14),dp(8),dp(14),dp(22));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    }
    TextView text(String s,int size,boolean bold,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setPadding(0,dp(3),0,dp(3));return t;}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    Button button(String s,Runnable run){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(14);b.setTextColor(ACCENT);b.setBackgroundTintList(ColorStateList.valueOf(PANEL));b.setOnClickListener(v->{if(!busy)run.run();else toast("Подождите завершения операции");});return b;}
    void action(String s,Runnable run){Button b=button(s,run);body.addView(b,new LinearLayout.LayoutParams(-1,dp(52)));}
    void heading(String s){body.addView(text(s,21,true,FG));}
    void note(String s){body.addView(text(s,14,false,MUTED));}
    void clear(String p){page=p;body.removeAllViews();updateStatus();}
    void updateStatus(){status.setText(busy?"Обработка…":selectedSave.isEmpty()?"KOTOR 1  ·  "+(connection.isEmpty()?"Не подключено":"Игровая папка"):selectedSave+(session!=null&&session.dirty()?"  ·  Есть изменения":""));}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void error(Throwable e){String s=e.getMessage();if(s==null||s.isEmpty())s=e.getClass().getSimpleName();new AlertDialog.Builder(this).setTitle("Операция остановлена").setMessage(s).setPositiveButton("Понятно",null).show();}
    <T> void work(String label,Task<T> job,Consumer<T> done){
        if(busy){toast("Подождите");return;}busy=true;status.setText(label);ProgressDialog dialog=new ProgressDialog(this);dialog.setMessage(label);dialog.setCancelable(false);dialog.show();
        worker.submit(()->{try{T result=job.run();runOnUiThread(()->{busy=false;dialog.dismiss();updateStatus();try{done.accept(result);}catch(Throwable e){error(e);}});}catch(Throwable e){runOnUiThread(()->{busy=false;dialog.dismiss();updateStatus();error(e);});}});
    }
    void connect(){
        work("Проверка доступа к игре…",()->{
            if(tlk!=null)try{tlk.close();}catch(Exception ignored){}tlk=null;
            if(resources!=null)resources.close();resources=null;itemCatalog=null;
            Doc files=null;String fs="Не выбрана",ss="Не найдена";try{files=access.files();if(files!=null)fs=files.name()+" · "+files.identity();}catch(Exception e){fs="Доступ утрачен: "+e.getMessage();}
            try{savesDir=access.saves();if(savesDir!=null&&savesDir.directory())ss=savesDir.name();else savesDir=null;}catch(Exception e){savesDir=null;ss="Недоступна: "+e.getMessage();}
            String rs;try{resources=access.resources();rs="KEY/BIF и override подключены";}catch(Exception e){rs="Неполный каталог: "+e.getMessage();}
            String ts;try{tlk=resources!=null?resources.tlk(female):access.looseTlk(female);ts=tlk==null?"TLK не найден":(female?"dialogf.tlk":"dialog.tlk")+" · CP1251";}catch(Exception e){ts="TLK недоступен: "+e.getMessage();}
            return new Connection(fs,ss,rs,ts);
        },v->{connection=v.files;resourcesStatus=v.resources;tlkStatus=v.tlk;showConnection();if(access.uri("game")==null)note("Выберите корень KOTOR или папку android_data/files в системном проводнике.");});
    }
    void showConnection(){
        clear("connection");heading("Игровые файлы");
        note("Выберите KOTOR через системный проводник. Не требуется root и доступ ко всем файлам.");
        card("KOTOR",connection.isEmpty()?"Папка ещё не выбрана":connection,()->pickTree(PICK_GAME,"game"));
        note("Если выбран корень провайдера, приложение ищет android_data/files и android_obb.");
        action("Выбрать папку KOTOR",()->pickTree(PICK_GAME,"game"));
        action("Выбрать отдельную папку saves",()->pickTree(PICK_SAVES,"saves"));
        action("Выбрать папку OBB / распакованных ресурсов",()->pickTree(PICK_BASE,"base"));
        LinearLayout r=new LinearLayout(this);r.addView(button("Выбрать main OBB",()->pickFile(PICK_MAIN)),new LinearLayout.LayoutParams(0,dp(50),1));r.addView(button("Выбрать patch OBB",()->pickFile(PICK_PATCH)),new LinearLayout.LayoutParams(0,dp(50),1));body.addView(r);
        note(resourcesStatus.isEmpty()?"Ресурсы не проверены":resourcesStatus);note(tlkStatus.isEmpty()?"Перевод не подключён":tlkStatus);
        Switch sw=new Switch(this);sw.setText("Использовать dialogf.tlk");sw.setTextColor(FG);sw.setChecked(female);sw.setOnCheckedChangeListener((b,v)->{if(busy)return;female=v;access.prefs.edit().putBoolean("female",v).apply();connect();});body.addView(sw);
        action("Обновить подключение",()->connect());action("Сбросить подключения",()->choose(()->{access.reset();session=null;selectedSave="";connect();}));action("Открыть список сохранений",()->showSlots());
    }
    void choose(Runnable next){if(session!=null&&session.dirty()){new AlertDialog.Builder(this).setTitle("Есть несохранённые изменения").setMessage("Сменить подключение или сохранение и отменить подготовленные изменения?").setNegativeButton("Остаться",null).setPositiveButton("Отменить изменения",(a,b)->{session=null;selectedSave="";next.run();}).show();}else next.run();}
    void pickTree(int code,String key){choose(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);Uri last=access.uri(key);if(last!=null)i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,last);startActivityForResult(i,code);});}
    void pickFile(int code){choose(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,code);});}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null){if(request==EXPORT)pendingZip=null;return;}Uri u=data.getData();
        if(request==EXPORT){
            byte[] z=pendingZip;pendingZip=null;if(z==null){toast("Повторите экспорт");return;}
            work("Запись и проверка ZIP…",()->{try(OutputStream o=getContentResolver().openOutputStream(u,"wt")){if(o==null)throw new IOException("Запись недоступна");o.write(z);}try(InputStream i=getContentResolver().openInputStream(u)){if(i==null)throw new IOException("Нет чтения для проверки");ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] x=new byte[65536];int n;while((n=i.read(x))!=-1){check(b.size()+n<=z.length,"Размер экспорта");b.write(x,0,n);}check(Arrays.equals(b.toByteArray(),z),"ZIP не прошёл проверку");}return "ZIP проверен";},s->{toast(s);showReview();});return;
        }
        String key=switch(request){case PICK_GAME->"game";case PICK_SAVES->"saves";case PICK_BASE->"base";case PICK_MAIN->"main";case PICK_PATCH->"patch";default->null;};if(key==null)return;
        try{int f=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);check((f&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,"Провайдер не дал право чтения");getContentResolver().takePersistableUriPermission(u,f);access.remember(key,u);session=null;selectedSave="";connect();}
        catch(Exception e){error(new IllegalArgumentException("Не удалось закрепить разрешение провайдера KOTOR: "+e.getMessage()));}
    }
    void card(String title,String sub,Runnable click){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(14),dp(11),dp(14),dp(11));l.setBackground(bg(PANEL,12));TextView t=text(title,17,true,FG);l.addView(t);if(sub!=null&&!sub.isEmpty())l.addView(text(sub,13,false,MUTED));if(click!=null){l.setClickable(true);l.setOnClickListener(v->{if(!busy)click.run();});}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(9);body.addView(l,lp);}
    boolean needsSave(){if(session==null){toast("Сначала откройте сохранение");showSlots();return true;}return false;}
    void showSlots(){if(savesDir==null){clear("saves");heading("Сохранения");note("Папка saves недоступна. Выберите её через KOTOR.");action("Выбрать saves",()->pickTree(PICK_SAVES,"saves"));return;}
        work("Чтение списка сохранений…",()->SaveSession.slots(savesDir),list->{clear("saves");heading("Сохранения");note("Найдено: "+list.size());if(list.isEmpty())note("В выбранной папке нет полного комплекта файлов KOTOR 1.");for(SaveSession.Slot s:list)card(s.title(),"Открыть сохранение",()->choose(()->work("Чтение сохранения…",()->new SaveSession(s.doc()),v->{session=v;selectedSave=s.title();showCharacters();})));});
    }
    void showCharacters(){if(needsSave())return;work("Чтение персонажей…",()->session.characters(tlk,female),list->{clear("characters");heading("Персонажи");Node p=session.party();card("Кредиты · "+p.num("PT_GOLD",4),"Опыт партии: "+p.num("PT_XP_POOL",5),()->editParty(p));for(SaveSession.Character c:list)card(c.name(),"Уровень "+c.level()+" · "+(c.who().equals("player")?"Главный герой":c.who()),()->showCharacter(c.who()));});}
    void editParty(Node p){form("Партия",new String[]{"Кредиты","Опыт партии"},new String[]{""+p.num("PT_GOLD",4),""+p.num("PT_XP_POOL",5)},v->edit("Изменение партии",r->session.partyEdit(p.token(),number(v[0]),number(v[1])),this::showCharacters));}
    void showCharacter(String who){currentWho=who;work("Чтение данных персонажа…",()->{for(SaveSession.Character c:session.characters(tlk,female))if(c.who().equals(who))return c;throw new IllegalArgumentException("Персонаж не найден");},c->{clear("character");heading(c.name());note("Уровень "+c.level()+" · "+c.who());
        Node n=c.node();if(who.equals("player"))action("Изменить имя",()->form("Имя героя",new String[]{"Имя (CP1251)"},new String[]{c.name()},v->edit("Имя",r->session.renamePlayer(c.token(),v[0],female),()->showCharacter(who))));
        card("Характеристики","СИЛ "+n.num("Str",0)+"   ЛОВ "+n.num("Dex",0)+"   ВЫН "+n.num("Con",0)+"\nИНТ "+n.num("Int",0)+"   МДР "+n.num("Wis",0)+"   ХАР "+n.num("Cha",0),()->traitForm(c,new String[]{"Str","Dex","Con","Int","Wis","Cha"},new String[]{"Сила","Ловкость","Выносливость","Интеллект","Мудрость","Харизма"}));
        card("Здоровье и Сила",n.num("CurrentHitPoints",3)+" / "+n.num("MaxHitPoints",3)+" HP  ·  "+n.num("CurrentForce",3)+" / "+n.num("MaxForcePoints",3)+" FP",()->traitForm(c,new String[]{"MaxHitPoints","HitPoints","MaxForcePoints","ForcePoints"},new String[]{"Макс. HP","HP","Макс. FP","FP"}));
        card("Опыт и мировоззрение","XP "+n.num("Experience",4)+" · "+n.num("GoodEvil",0)+" / 100",()->traitForm(c,new String[]{"Experience","GoodEvil","SkillPoints","Min1HP"},new String[]{"Опыт","Мировоззрение","Свободные навыки","Min1HP (0/1)"}));
        card("Внешность","ID "+n.num("Appearance_Type",2),()->pickTable("appearance","Внешность",(row,digest)->edit("Внешность",r->{checkTable(r,"appearance",digest);session.traits(who,c.token(),Map.of("Appearance_Type",(long)row.id),r);},()->showCharacter(who))));
        card("Портрет","ID "+n.num("PortraitId",2),()->pickTable("portraits","Портрет",(row,digest)->edit("Портрет",r->{checkTable(r,"portraits",digest);session.traits(who,c.token(),Map.of("PortraitId",(long)row.id),r);},()->showCharacter(who))));
        card("Навыки",n.list("SkillList").size()+" навыков",()->showSkills(c));card("Таланты",n.list("FeatList").size()+" талантов",()->showFeats(c));
        card("Классы и Сила",n.list("ClassList").size()+" классов",()->showClasses(c));card("Экипировка","Просмотр и безопасный обмен предмета",()->showEquipment(who));
    });}
    void traitForm(SaveSession.Character c,String[] fields,String[] labels){
        String[] defaults=new String[fields.length];for(int j=0;j<fields.length;j++)defaults[j]=""+c.node().f(fields[j],-1).number();
        form("Изменить параметры",labels,defaults,v->{Map<String,Long> m=new LinkedHashMap<>();for(int j=0;j<fields.length;j++){long n=number(v[j]);if(n!=c.node().f(fields[j],-1).number())m.put(fields[j],n);}if(m.isEmpty())return;edit("Изменение параметров",r->session.traits(c.who(),c.token(),m,r),()->showCharacter(c.who()));});
    }
    long number(String s){try{return Long.parseLong(s.trim());}catch(Exception e){throw new IllegalArgumentException("Введите целое число");}}
    void form(String title,String[] labels,String[] vals,Consumer<String[]> run){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(18),dp(8),dp(18),dp(8));List<EditText> es=new ArrayList<>();for(int j=0;j<labels.length;j++){l.addView(text(labels[j],13,false,MUTED));EditText e=new EditText(this);e.setText(vals[j]);e.setSingleLine(true);if(vals[j].matches("-?[0-9]+"))e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);else e.setInputType(android.text.InputType.TYPE_CLASS_TEXT);l.addView(e);es.add(e);}ScrollView scroll=new ScrollView(this);scroll.addView(l);new AlertDialog.Builder(this).setTitle(title).setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Применить",(d,w)->{try{String[] v=new String[es.size()];for(int j=0;j<v.length;j++)v[j]=es.get(j).getText().toString();run.accept(v);}catch(Throwable e){error(e);}}).show();}
    Resources fresh(){try{return access.resources();}catch(Exception e){return null;}}
    void edit(String label,Edit e,Runnable refresh){work(label+"…",()->{try(Resources r=fresh()){e.run(r);}return true;},x->{updateStatus();refresh.run();});}
    void checkTable(Resources r,String table,String digest)throws IOException{check(r!=null&&r.table(table).digest.equals(digest),"Таблица изменилась. Откройте каталог заново.");}
    interface RowSelect{void chosen(PickRow r,String digest);}
    Rows rows(String table)throws IOException{check(resources!=null,"Подключите игровые ресурсы");List<PickRow> x=new ArrayList<>();for(Resources.Row r:resources.rows(table,tlk))if(r.available())x.add(new PickRow(r.id(),r.title(),r.label()));return new Rows(table,resources.table(table).digest,x);}
    void pickTable(String table,String title,RowSelect run){work("Чтение "+table+".2da…",()->rows(table),r->picker(title,r.rows,p->p.title+"  ["+p.id+"]"+(p.label!=null?" · "+p.label:""),p->run.chosen(p,r.digest)));}
    <T> void picker(String title,List<T> all,Function<T,String> label,Consumer<T> selected){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(12),dp(4),dp(12),dp(8));EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Поиск по имени / ID");l.addView(search);ListView list=new ListView(this);l.addView(list,new LinearLayout.LayoutParams(-1,dp(420)));List<T> filtered=new ArrayList<>();ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<String>());list.setAdapter(adapter);
        Runnable filter=()->{filtered.clear();adapter.clear();String q=lower(search.getText().toString().trim());for(T p:all)if(lower(label.apply(p)).contains(q)){filtered.add(p);adapter.add(label.apply(p));}adapter.notifyDataSetChanged();};filter.run();
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){filter.run();}public void afterTextChanged(Editable e){}});
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setView(l).setNegativeButton("Закрыть",null).create();list.setOnItemClickListener((a,v,pos,id)->{T p=filtered.get(pos);d.dismiss();selected.accept(p);});d.show();
    }
    void showSkills(SaveSession.Character c){work("Чтение навыков…",()->rows("skills"),r->{clear("skills");heading("Навыки · "+c.name());for(PickRow x:r.rows){if(x.id>=c.node().list("SkillList").size())continue;long rank=c.node().list("SkillList").get(x.id).num("Rank",0);card(x.title,"Ранг "+rank,()->form("Ранг навыка",new String[]{"0–255"},new String[]{""+rank},v->edit("Навык",res->{checkTable(res,"skills",r.digest);session.skill(c.who(),c.token(),x.id,i(number(v[0])),res);},()->showCharacter(c.who()))));}});}
    void showFeats(SaveSession.Character c){work("Чтение талантов…",()->{Map<Integer,String> labels=new HashMap<>();if(resources!=null)for(PickRow x:rows("feat").rows)labels.put(x.id,x.title);return labels;},labels->{clear("feats");heading("Таланты · "+c.name());action("Добавить талант",()->pickTable("feat","Талант",(row,digest)->edit("Талант",r->{checkTable(r,"feat",digest);session.feat(c.who(),c.token(),row.id,true,r);},()->showCharacter(c.who()))));for(Node n:c.node().list("FeatList")){int id=i(n.num("Feat",2));card(labels.getOrDefault(id,"ID "+id),"Удалить",()->confirm("Удалить талант?",()->edit("Талант",r->session.feat(c.who(),c.token(),id,false,r),()->showCharacter(c.who()))));}});}
    void showClasses(SaveSession.Character c){work("Чтение классов…",()->{Map<Integer,String> labels=new HashMap<>();if(resources!=null)for(PickRow x:rows("classes").rows)labels.put(x.id,x.title);return labels;},labels->{clear("classes");heading("Классы · "+c.name());List<Node> cls=c.node().list("ClassList");for(int j=0;j<cls.size();j++){int ix=j;Node n=cls.get(j);int id=i(n.num("Class",5));long lv=n.num("ClassLevel",3);card(labels.getOrDefault(id,"Класс "+id),"Уровень "+lv,()->form("Уровень существующего класса",new String[]{"Уровень (1–20)"},new String[]{""+lv},v->edit("Класс",r->session.classEdit(c.who(),c.token(),ix,null,i(number(v[0])),r),()->showCharacter(c.who()))));
        action("Заменить класс "+(j+1),()->pickTable("classes","Класс",(row,digest)->edit("Класс",r->{checkTable(r,"classes",digest);session.classEdit(c.who(),c.token(),ix,row.id,null,r);},()->showCharacter(c.who()))));
        if(n.maybe("KnownList0")!=null)action("Способности Силы · "+n.list("KnownList0").size(),()->showPowers(c,ix,n));
    }});}
    void showPowers(SaveSession.Character c,int ci,Node n){work("Чтение Силы…",()->{Map<Integer,String> labels=new HashMap<>();if(resources!=null)for(PickRow x:rows("spells").rows)labels.put(x.id,x.title);return labels;},labels->{clear("powers");heading("Силы · "+c.name());action("Добавить силу",()->pickTable("spells","Сила",(row,digest)->edit("Сила",r->{checkTable(r,"spells",digest);session.power(c.who(),c.token(),ci,row.id,true,r);},()->showCharacter(c.who()))));for(Node p:n.list("KnownList0")){int id=i(p.num("Spell",2));card(labels.getOrDefault(id,"ID "+id),"Удалить",()->confirm("Удалить силу?",()->edit("Сила",r->session.power(c.who(),c.token(),ci,id,false,r),()->showCharacter(c.who()))));}});}
    void showInventory(){if(needsSave())return;work("Чтение инвентаря…",()->session.inventory(tlk,female),list->{clear("inventory");heading("Инвентарь");note(list.size()+" записей");action("Добавить из файлов игры",()->catalog());action("Найти предмет",()->picker("Инвентарь",list,x->x.name()+" ×"+x.quantity()+" · "+x.tag(),this::itemDialog));for(SaveSession.InventoryItem it:list.subList(0,Math.min(60,list.size())))card(it.name()+" ×"+it.quantity(),it.tag()+(it.plot()?" · квестовый":""),()->itemDialog(it));if(list.size()>60)note("Показаны первые 60 записей. Используйте поиск по всему инвентарю.");});}
    void itemDialog(SaveSession.InventoryItem it){new AlertDialog.Builder(this).setTitle(it.name()).setMessage(it.tag()+" · количество "+it.quantity()).setNegativeButton("Закрыть",null).setNeutralButton("Удалить",(d,w)->confirm("Удалить запись из копии?",()->edit("Удаление",r->session.remove(it.index(),it.token()),this::showInventory))).setPositiveButton("Количество",(d,w)->form("Количество",new String[]{"1–65535"},new String[]{""+it.quantity()},v->edit("Количество",r->session.quantity(it.index(),it.token(),i(number(v[0])),r),this::showInventory))).show();}
    void catalog(){if(resources==null){toast("Подключите chitin.key, BIF и override");return;}if(itemCatalog!=null){catalogPicker();return;}work("Сканирование UTI из игровых файлов…",()->{List<Resources.Item> list=new ArrayList<>();for(String n:resources.utiNames())list.add(resources.describeItem(n,tlk,female));return list;},l->{itemCatalog=l;catalogPicker();});}
    void catalogPicker(){picker("Предметы игры",itemCatalog,x->x.title()+" · "+x.resref()+" · "+x.origin()+(x.ready()?"":" · заблокирован"),x->{if(!x.ready()){toast("Заблокирован: "+x.error());return;}form(x.title(),new String[]{"Количество"},new String[]{"1"},v->edit("Добавление",r->{check(r!=null&&sha(r.read(x.resref(),2025)).equals(x.token()),"Шаблон изменился. Обновите подключение.");session.add(x.resref(),i(number(v[0])),r,tlk,female);},this::showInventory));});}
    void showEquipment(String who){work("Чтение экипировки…",()->session.equipment(who,tlk,female),list->{clear("equipment");heading("Экипировка");note("Обмен разрешён только в занятых неоружейных слотах и при одинаковом BaseItem.");for(SaveSession.InventoryItem x:list)card(x.name(),"Слот "+x.index()+" · "+x.tag(),()->work("Чтение инвентаря…",()->session.inventory(tlk,female),inv->{List<SaveSession.InventoryItem> cand=new ArrayList<>();for(SaveSession.InventoryItem i:inv)if(i.base()==x.base()&&i.quantity()==1&&!i.plot())cand.add(i);picker("Обмен на предмет",cand,it->it.name()+" · "+it.tag(),it->edit("Обмен экипировки",r->session.swap(it.index(),it.token(),who,x.index(),x.token(),r),()->showCharacter(who)));}));});}
    void confirm(String message,Runnable run){new AlertDialog.Builder(this).setTitle("Подтверждение").setMessage(message).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(d,w)->run.run()).show();}
    void saveZip(byte[] z,String filename){pendingZip=z;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/zip");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,filename);startActivityForResult(i,EXPORT);}
    void showReview(){if(needsSave())return;clear("review");heading("Проверка изменений");action("Резервная ZIP-копия оригинала",()->confirm("Закройте KOTOR. Экспортировать неизменённый оригинал?",()->work("Проверка оригинала…",()->session.backupZip(),z->saveZip(z,"KSE_original_backup.zip"))));if(!session.dirty()){note("Нет изменений. Исходные файлы не редактировались.");return;}for(String s:session.changes())card(s,"",null);note("Перед записью полностью закройте KOTOR. Будет создан отдельный слот; исходный сейв останется без изменений. Запуск новой копии в игре не проверен.");action("Создать новый слот KOTOR",()->confirm("Игра закрыта? Создать проверенную копию в новой папке? Оригинал не перезаписывается.",()->work("Создание копии через провайдер…",()->{check(savesDir!=null,"Папка saves недоступна");try(Resources r=fresh()){return session.publish(savesDir,r);}},v->{toast("Создан слот: "+v);selectedSave="";session=null;showSlots();})));
        action("Экспортировать ZIP-копию",()->confirm("Закройте игру. Создать ZIP со всеми файлами сохранения?",()->work("Проверка ZIP-копии…",()->{try(Resources r=fresh()){return session.exportZip(r);}},z->saveZip(z,"KSE_save_copy.zip"))));
        action("Отменить все изменения",()->confirm("Очистить подготовленные изменения?",()->{session.reset();showReview();}));}
}
