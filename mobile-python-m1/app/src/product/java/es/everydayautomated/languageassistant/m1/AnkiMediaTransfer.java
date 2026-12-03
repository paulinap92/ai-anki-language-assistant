package es.everydayautomated.languageassistant.m1;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** Grants AnkiDroid temporary read permission for one generated audio file. */
final class AnkiMediaTransfer {
    private final Context context;
    AnkiMediaTransfer(Context c){context=c.getApplicationContext();}
    String transfer(File file)throws Exception{
        new AnkiReader(context).requireAccess();
        File directory=new File(context.getCacheDir(),"anki_audio_export").getCanonicalFile();
        File source=file.getCanonicalFile();
        if(!directory.equals(source.getParentFile())||!source.isFile()||source.length()==0||source.length()>20*1024*1024)
            throw new IOException("Invalid audio file");
        if(!source.getName().matches("[A-Za-z0-9_.-]+\\.(wav|mp3)"))throw new IOException("Unsupported audio");
        Uri uri=FileProvider.getUriForFile(context,context.getPackageName()+".anki-media",source);
        context.grantUriPermission("com.ichi2.anki",uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{
            ContentValues values=new ContentValues();
            values.put("file_uri",uri.toString());values.put("preferred_name","la_"+UUID.randomUUID().toString().replace("-",""));
            Uri result=context.getContentResolver().insert(Uri.parse("content://"+AnkiReader.AUTHORITY+"/media"),values);
            if(result==null)throw new IOException("AnkiDroid media import failed");
            String name=result.getLastPathSegment();
            if(name==null||!name.matches("[A-Za-z0-9_.-]+\\.(?i:mp3|wav|wave|mpeg)"))
                throw new IOException("Unexpected media filename");
            return name;
        }finally{
            context.revokeUriPermission("com.ichi2.anki",uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
    }
}
