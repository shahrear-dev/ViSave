package dev.shahrear.visave;

import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;

final class Folder {
    interface Stop { boolean stopped(); }
    static Uri root(String tree){
        Uri uri=Uri.parse(tree);
        return DocumentsContract.buildDocumentUriUsingTree(uri,DocumentsContract.getTreeDocumentId(uri));
    }
    static Uri save(Context app,String tree,String name,String mime,File file,Stop stop) throws IOException {
        ContentResolver cr=app.getContentResolver();
        Uri dest=DocumentsContract.createDocument(cr,root(tree),mime,name);
        if(dest==null) throw new IOException();
        try(InputStream in=new FileInputStream(file); OutputStream out=cr.openOutputStream(dest)){
            if(out==null) throw new IOException();
            byte[] data=new byte[65536];
            int n;
            while((n=in.read(data))!=-1){
                if(stop.stopped()) throw new InterruptedIOException();
                out.write(data,0,n);
            }
            return dest;
        } catch(Exception ex){
            DocumentsContract.deleteDocument(cr,dest);
            throw ex;
        }
    }
}
