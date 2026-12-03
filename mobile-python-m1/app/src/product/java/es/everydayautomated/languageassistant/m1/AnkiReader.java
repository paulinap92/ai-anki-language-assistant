package es.everydayautomated.languageassistant.m1;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import java.util.*;
import org.json.*;

/** Read-only subset of the documented AnkiDroid FlashCardsContract.
 * No insert/update/delete; no network, collection file or private database access.
 */
final class AnkiReader {
    static final String AUTHORITY="com.ichi2.anki.flashcards";
    static final String PERMISSION="com.ichi2.anki.permission.READ_WRITE_DATABASE";
    private final Context context;
    AnkiReader(Context context){this.context=context.getApplicationContext();}
    static boolean available(Context c){return c.getPackageManager().resolveContentProvider(AUTHORITY,0)!=null;}
    static boolean permitted(Context c){return c.checkSelfPermission(PERMISSION)==PackageManager.PERMISSION_GRANTED;}
    void requireAccess(){
        if(!available(context))throw new IllegalStateException("AnkiDroid provider unavailable");
        if(!permitted(context))throw new SecurityException("AnkiDroid permission required");
    }
    Cursor query(String path,String[] projection,String selection){
        requireAccess();
        Cursor c=context.getContentResolver().query(Uri.parse("content://"+AUTHORITY+"/"+path),projection,selection,null,null);
        if(c==null)throw new IllegalStateException("AnkiDroid returned no cursor");
        return c;
    }
    static final class Deck {
        final long id;final String name;
        Deck(long id,String name){this.id=id;this.name=name;}
        @Override public String toString(){return name;}
    }
    private static final class Model{
        final String name;final String[] fields;
        Model(String name,String[] fields){this.name=name;this.fields=fields;}
    }
    List<Deck> decks(){
        List<Deck> list=new ArrayList<>();
        try(Cursor c=query("decks",new String[]{"deck_id","deck_name"},null)){
            int id=c.getColumnIndexOrThrow("deck_id"),name=c.getColumnIndexOrThrow("deck_name");
            while(c.moveToNext())list.add(new Deck(c.getLong(id),c.getString(name)));
        }
        Collections.sort(list,Comparator.comparing(d->d.name,String.CASE_INSENSITIVE_ORDER));
        return list;
    }
    static String deckSearch(String name){
        // Quote the entire search term. Escape literal wildcards and quote characters.
        return "\"deck:"+name.replace("\\","\\\\").replace("\"","\\\"").replace("*","\\*").replace("_","\\_")+"\"";
    }
    String readDeck(long deckId)throws Exception{
        Deck selected=null;
        for(Deck d:decks())if(d.id==deckId){selected=d;break;}
        if(selected==null)throw new IllegalStateException("Deck no longer exists");
        return readNotes(deckSearch(selected.name), false);
    }
    String readSupportedCollection() throws Exception {return readNotes(null,true);}
    String modelSchemas() throws Exception {
        JSONArray result=new JSONArray();
        try(Cursor c=query("models",new String[]{"_id","name","field_names"},null)){
            int id=c.getColumnIndexOrThrow("_id"),name=c.getColumnIndexOrThrow("name"),fields=c.getColumnIndexOrThrow("field_names");
            while(c.moveToNext())result.put(new JSONObject().put("id",c.getLong(id)).put("name",c.getString(name)).put("fields",new JSONArray(Arrays.asList(c.getString(fields).split("\u001f",-1)))));
        }
        return result.toString();
    }
    private String readNotes(String search,boolean supportedOnly)throws Exception{
        Map<Long,Model> models=new HashMap<>();
        try(Cursor c=query("models",new String[]{"_id","name","field_names"},null)){
            int id=c.getColumnIndexOrThrow("_id"),name=c.getColumnIndexOrThrow("name"),fields=c.getColumnIndexOrThrow("field_names");
            while(c.moveToNext())models.put(c.getLong(id),new Model(c.getString(name),c.getString(fields).split("\u001f",-1)));
        }
        JSONArray result=new JSONArray();
        try(Cursor c=query("notes",new String[]{"_id","mid","flds"},search)){
            int id=c.getColumnIndexOrThrow("_id"),mid=c.getColumnIndexOrThrow("mid"),flds=c.getColumnIndexOrThrow("flds");
            while(c.moveToNext()){
                Model model=models.get(c.getLong(mid));
                if(model==null){if(supportedOnly)throw new IllegalStateException("Unknown note type during duplicate scan");continue;}
                if(supportedOnly&&!model.name.equals("AI Vocabulary Light Card")&&!model.name.equals("AI Grammar Light Card"))continue;
                String[] values=c.getString(flds).split("\u001f",-1);
                if(values.length!=model.fields.length){if(supportedOnly)throw new IllegalStateException("Invalid note fields during duplicate scan");continue;}
                JSONObject fields=new JSONObject();
                for(int i=0;i<values.length;i++)fields.put(model.fields[i],new JSONObject().put("value",values[i]));
                result.put(new JSONObject().put("note",c.getLong(id)).put("modelName",model.name).put("fields",fields));
            }
        }
        return result.toString();
    }
}
