package org.kseandroid.app;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.*;
import org.kseandroid.core.Storage;
import static org.kseandroid.core.Binary.*;

final class SafDoc implements Storage.Doc {
    private static final String[] PROJ={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE};
    final ContentResolver resolver;final Uri tree,uri;final String id,name,mime;final int flags;final long declared;
    SafDoc(ContentResolver r,Uri tree,String id,String name,String mime,int flags,long size){this.resolver=r;this.tree=tree;this.id=id;this.name=name;this.mime=mime;this.flags=flags;this.declared=size;uri=tree==null?null:DocumentsContract.buildDocumentUriUsingTree(tree,id);}
    static SafDoc root(ContentResolver r,Uri tree)throws IOException{check(DocumentsContract.isTreeUri(tree),"Выберите папку через системный проводник");return query(r,tree,DocumentsContract.getTreeDocumentId(tree));}
    static SafDoc query(ContentResolver r,Uri tree,String id)throws IOException{Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);try(Cursor c=r.query(uri,PROJ,null,null,null)){if(c==null||!c.moveToFirst())throw new IOException("Документ недоступен");return from(r,tree,c);}}
    static SafDoc from(ContentResolver r,Uri tree,Cursor c){return new SafDoc(r,tree,c.getString(0),c.getString(1),c.getString(2),c.getInt(3),c.isNull(4)?-1:c.getLong(4));}
    public String name(){return name;}public String identity(){return uri.toString();}public boolean directory(){return Document.MIME_TYPE_DIR.equals(mime);}
    public List<Storage.Doc> children()throws IOException{
        check(directory(),"Не папка");Uri u=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);List<Storage.Doc> out=new ArrayList<>();
        try(Cursor c=resolver.query(u,PROJ,null,null,null)){if(c==null)throw new IOException("Провайдер не открыл "+name);Set<String> ids=new HashSet<>();while(c.moveToNext()){SafDoc d=from(resolver,tree,c);check(ids.add(d.id),"Дубликат документа");out.add(d);if(out.size()>100000)throw new IOException("Слишком большая папка");}}return out;
    }
    static Storage.Source source(ContentResolver r,Uri u,long sizeHint)throws IOException{
        ParcelFileDescriptor p=r.openFileDescriptor(u,"r");if(p==null)throw new IOException("Не удалось открыть документ");
        FileInputStream in=new ParcelFileDescriptor.AutoCloseInputStream(p);FileChannel ch=in.getChannel();
        long size;
        try{size=ch.size();ch.position(0);if(size<=0&&sizeHint>0)throw new IOException("Размер недоступен");if(p.getStatSize()<0&&size==0)throw new IOException("Поток не поддерживает seek");}
        catch(Exception e){
            in.close();
            // For pipes allow bounded buffering of individual small documents, never an entire large OBB.
            if(sizeHint>64L*1024*1024)throw new IOException("OBB не поддерживает произвольный доступ. Выберите распакованные ресурсы или доступный OBB.",e);
            try(InputStream s=r.openInputStream(u)){if(s==null)throw new IOException("Документ недоступен");ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[65536];int n;while((n=s.read(buf))!=-1){if(b.size()+n>64*1024*1024)throw new IOException("Непозиционируемый файл больше 64 МБ; нужен seekable provider");b.write(buf,0,n);}byte[] v=b.toByteArray();
                return new Storage.Source(){public long size(){return v.length;}public byte[] read(long off,int n){return cut(v,off,n);}public void close(){}};}
        }
        final long len=size;
        return new Storage.Source(){public long size()throws IOException{check(ch.size()==len,"Документ изменился");return len;}public synchronized byte[] read(long off,int n)throws IOException{range(off,n,size());ByteBuffer b=ByteBuffer.allocate(n);ch.position(off);while(b.hasRemaining()){int x=ch.read(b);if(x<=0)throw new EOFException("Чтение документа");}return b.array();}public void close()throws IOException{in.close();}};
    }
    public Storage.Source open()throws IOException{check(!directory(),"Не файл");return source(resolver,uri,declared);}
    public boolean canCreate(){return directory()&&(flags&Document.FLAG_DIR_SUPPORTS_CREATE)!=0;}
    public boolean canRename(){return (flags&Document.FLAG_SUPPORTS_RENAME)!=0;}
    SafDoc create(String type,String n)throws IOException{Storage.safeName(n);check(canCreate(),"Провайдер не разрешил создавать документы");Uri u=DocumentsContract.createDocument(resolver,uri,type,n);if(u==null)throw new IOException("Не удалось создать "+n);return query(resolver,tree,DocumentsContract.getDocumentId(u));}
    public Storage.Doc createDir(String n)throws IOException{return create(Document.MIME_TYPE_DIR,n);}
    public Storage.Doc createFile(String n)throws IOException{return create("application/octet-stream",n);}
    public void write(byte[] b)throws IOException{check(!directory()&&(flags&Document.FLAG_SUPPORTS_WRITE)!=0,"Документ только для чтения");try(OutputStream o=resolver.openOutputStream(uri,"wt")){if(o==null)throw new IOException("Нет потока записи");o.write(b);}}
    public Storage.Doc rename(String n)throws IOException{Storage.safeName(n);check(canRename(),"Провайдер не поддерживает переименование");Uri u=DocumentsContract.renameDocument(resolver,uri,n);if(u==null)throw new IOException("Не удалось переименовать");return query(resolver,tree,DocumentsContract.getDocumentId(u));}
    public void delete()throws IOException{if(directory())for(Storage.Doc f:children())f.delete();if(!DocumentsContract.deleteDocument(resolver,uri))throw new IOException("Не удалось удалить временный документ "+name);}
}
