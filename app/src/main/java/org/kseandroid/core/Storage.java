package org.kseandroid.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.kseandroid.core.Binary.*;

public interface Storage {
    interface Source extends AutoCloseable {
        long size() throws IOException;
        byte[] read(long off,int count) throws IOException;
        default byte[] all(int max)throws IOException{long n=size();check(n<=max,"Файл превышает лимит");return read(0,i(n));}
        @Override void close() throws IOException;
    }
    interface Doc {
        String name(); String identity(); boolean directory();
        List<Doc> children() throws IOException;
        Source open() throws IOException;
        default Doc child(String name)throws IOException{
            check(directory(),"Не папка");Doc match=null;
            for(Doc d:children())if(lower(d.name()).equals(lower(name))){check(match==null,"Конфликт регистра: "+name);match=d;}
            return match;
        }
        default Doc at(String relative)throws IOException{Doc d=this;for(String p:path(relative).split("/")){if(d==null||!d.directory())return null;d=d.child(p);}return d;}
        default byte[] bytes(int max)throws IOException{try(Source s=open()){return s.all(max);}}
        default boolean canCreate(){return false;}default boolean canRename(){return false;}
        default Doc createDir(String n)throws IOException{throw new IOException("Запись недоступна");}
        default Doc createFile(String n)throws IOException{throw new IOException("Запись недоступна");}
        default void write(byte[] data)throws IOException{throw new IOException("Запись недоступна");}
        default Doc rename(String n)throws IOException{throw new IOException("Переименование недоступно");}
        default void delete()throws IOException{throw new IOException("Удаление недоступно");}
    }
    class FileSource implements Source {
        final RandomAccessFile f;final long length;
        public FileSource(File file)throws IOException{f=new RandomAccessFile(file,"r");length=f.length();}
        public long size()throws IOException{check(length==f.length(),"Файл изменился");return length;}
        public synchronized byte[] read(long p,int n)throws IOException{range(p,n,size());byte[] b=new byte[n];f.seek(p);f.readFully(b);return b;}
        public void close()throws IOException{f.close();}
    }
    class LocalDoc implements Doc {
        final File f;public LocalDoc(File f){this.f=f;}
        public String name(){return f.getName();}public String identity(){return f.getAbsolutePath();}public boolean directory(){return f.isDirectory();}
        public List<Doc> children()throws IOException{File[] a=f.listFiles();if(a==null)throw new IOException("Не читается "+f);List<Doc> l=new ArrayList<>();for(File x:a){check(!Files.isSymbolicLink(x.toPath()),"Символическая ссылка");l.add(new LocalDoc(x));}return l;}
        public Source open()throws IOException{return new FileSource(f);}
        public boolean canCreate(){return f.isDirectory()&&f.canWrite();}public boolean canRename(){return f.canWrite();}
        public Doc createDir(String n)throws IOException{safeName(n);File x=new File(f,n);if(!x.mkdir())throw new IOException("Не создана папка "+n);return new LocalDoc(x);}
        public Doc createFile(String n)throws IOException{safeName(n);File x=new File(f,n);if(!x.createNewFile())throw new IOException("Файл существует");return new LocalDoc(x);}
        public void write(byte[] b)throws IOException{try(FileOutputStream o=new FileOutputStream(f)){o.write(b);o.getFD().sync();}}
        public Doc rename(String n)throws IOException{safeName(n);File t=new File(f.getParentFile(),n);if(t.exists()||!f.renameTo(t))throw new IOException("Не удалось переименовать");return new LocalDoc(t);}
        public void delete()throws IOException{if(directory())for(Doc d:children())d.delete();if(!f.delete())throw new IOException("Не удалено "+f);}
    }
    static void safeName(String n){check(n!=null&&!n.isEmpty()&&!n.equals(".")&&!n.equals("..")&&!n.matches(".*[/\\\\:\\x00].*"),"Недопустимое имя файла");}
}
