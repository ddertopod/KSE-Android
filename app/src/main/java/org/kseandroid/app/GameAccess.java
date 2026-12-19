package org.kseandroid.app;
import android.content.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.kseandroid.core.*;
import org.kseandroid.core.Storage.*;
import static org.kseandroid.core.Binary.*;

final class GameAccess {
    final Context ctx;final ContentResolver r;final android.content.SharedPreferences prefs;
    GameAccess(Context c){ctx=c;r=c.getContentResolver();prefs=c.getSharedPreferences("game_access",Context.MODE_PRIVATE);}
    Uri uri(String key){String s=prefs.getString(key,null);return s==null?null:Uri.parse(s);}
    void remember(String key,Uri u){
        android.content.SharedPreferences.Editor e=prefs.edit();
        if(key.equals("game")&&!u.equals(uri("game"))){e.remove("saves").remove("base").remove("main").remove("patch");}
        if(key.equals("base")&&!u.equals(uri("base"))){e.remove("main").remove("patch");}
        e.putString(key,u.toString()).apply();
    }
    void reset(){prefs.edit().remove("game").remove("saves").remove("base").remove("main").remove("patch").apply();}
    Doc root(String key)throws IOException{Uri u=uri(key);return u==null?null:SafDoc.root(r,u);}
    Doc gameRoot()throws IOException{return root("game");}
    Doc files()throws IOException{
        Doc g=gameRoot();if(g==null)return null;
        Doc data=g.child("android_data");if(data!=null&&data.directory()){Doc f=data.child("files");if(f!=null&&f.directory())return f;}
        Doc f=g.child("files");if(f!=null&&f.directory())return f;
        return g;
    }
    Doc saves()throws IOException{Doc s=root("saves");if(s!=null)return s;Doc f=files();return f==null?null:f.child("saves");}
    Doc expanded(Doc d)throws IOException{
        if(d==null||!d.directory())return null;
        if(d.child("chitin.key")!=null)return d;Doc a=d.child("assets");if(a!=null&&a.directory()&&a.child("chitin.key")!=null)return a;return null;
    }
    List<Resources.Layer> layers()throws IOException{
        List<Resources.Layer> out=new ArrayList<>();File cache=new File(ctx.getCacheDir(),"kse-assets");if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Не удалось открыть кэш");
        try{
            Doc base=root("base");Doc g=gameRoot(),f=files();if(base==null&&g!=null){Doc d=g.child("android_obb");if(d!=null&&d.directory())base=d;}
            Uri main=uri("main"),patch=uri("patch");String prefix=null;
            if(main!=null){ZipLayer z=new ZipLayer(SafDoc.source(r,main,-1),cache,"Основной OBB",null);out.add(z);prefix=z.prefix();}
            else if(base!=null&&expanded(base)==null){
                List<Doc> mains=new ArrayList<>(),patches=new ArrayList<>();for(Doc d:base.children())if(!d.directory()){
                    String n=lower(d.name());if(n.startsWith("main.")&&n.endsWith(".obb"))mains.add(d);if(n.startsWith("patch.")&&n.endsWith(".obb"))patches.add(d);}
                check(mains.size()<=1&&patches.size()<=1,"Несколько OBB. Выберите main/patch вручную.");
                if(mains.size()==1){ZipLayer z=new ZipLayer(mains.get(0).open(),cache,mains.get(0).name(),null);out.add(z);prefix=z.prefix();}
                if(patch==null&&patches.size()==1){check(prefix!=null,"Patch без main");out.add(new ZipLayer(patches.get(0).open(),cache,patches.get(0).name(),prefix));}
            }
            if(patch!=null){check(prefix!=null,"Сначала выберите основной OBB");out.add(new ZipLayer(SafDoc.source(r,patch,-1),cache,"Patch OBB",prefix));}
            Doc ext=expanded(base);if(ext!=null)out.add(new Resources.DirLayer(ext,"Распакованные ресурсы"));
            Doc gext=expanded(g);if(gext!=null&&(ext==null||!ext.identity().equals(gext.identity()))&&(f==null||!f.identity().equals(gext.identity())))out.add(new Resources.DirLayer(gext,"KOTOR"));
            if(f!=null)out.add(new Resources.DirLayer(f,"Текущая папка files"));
            return out;
        }catch(Exception e){for(Resources.Layer l:out)try{l.close();}catch(Exception ignored){}throw e;}
    }
    Resources resources()throws IOException{Doc f=files();check(f!=null&&f.directory()&&(f.child("saves")!=null||f.child("override")!=null||f.child("dialog.tlk")!=null||f.child("chitin.key")!=null),"Подключите действующую папку KOTOR / android_data / files");return new Resources(layers());}
    Resources.Tlk looseTlk(boolean female)throws IOException{
        Doc f=files();if(f==null)return null;Doc t=f.child(female?"dialogf.tlk":"dialog.tlk");return t==null?null:new Resources.Tlk(t.bytes(64*1024*1024));
    }
}
