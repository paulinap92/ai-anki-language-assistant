package es.everydayautomated.languageassistant.m1;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import org.json.*;

/** Only creates missing types. Updates only the template of a type created by this call. */
final class AnkiTemplateInstaller {
    private final Context context;
    private final AnkiReader reader;
    AnkiTemplateInstaller(Context c){context=c.getApplicationContext();reader=new AnkiReader(context);}
    static ContentValues modelValues(JSONObject model,long deck)throws Exception{
        JSONArray fields=model.getJSONArray("fields");
        StringBuilder names=new StringBuilder();
        for(int i=0;i<fields.length();i++){
            String name=fields.getString(i);
            if(name.isEmpty()||name.indexOf(31)>=0)throw new IllegalArgumentException("Invalid field");
            if(i>0)names.append((char)31);
            names.append(name);
        }
        ContentValues v=new ContentValues();
        v.put("name",model.getString("name"));v.put("field_names",names.toString());
        v.put("num_cards",1);v.put("css",model.getString("css"));v.put("deck_id",deck);v.put("sort_field_index",0);
        return v;
    }
    boolean install(JSONObject model,long deck)throws Exception{
        new AnkiWriter(context).verifyDeck(deck);
        JSONArray existing=new JSONArray(reader.modelSchemas());
        for(int i=0;i<existing.length();i++)if(model.getString("name").equals(existing.getJSONObject(i).getString("name")))return false;
        reader.requireAccess();
        Uri modelUri=context.getContentResolver().insert(Uri.parse("content://"+AnkiReader.AUTHORITY+"/models"),modelValues(model,deck));
        if(modelUri==null||!AnkiReader.AUTHORITY.equals(modelUri.getAuthority()))throw new IllegalStateException("Note type creation failed");
        long id=Long.parseLong(modelUri.getLastPathSegment());
        // Check the returned id and name before touching its template.
        boolean match=false;
        JSONArray actual=new JSONArray(reader.modelSchemas());
        for(int i=0;i<actual.length();i++){
            JSONObject row=actual.getJSONObject(i);
            if(row.getLong("id")==id && row.getString("name").equals(model.getString("name"))
                && row.getJSONArray("fields").toString().equals(model.getJSONArray("fields").toString()))match=true;
        }
        if(!match)throw new IllegalStateException("New note type schema mismatch");
        Uri template=modelUri.buildUpon().appendPath("templates").appendPath("0").build();
        ContentValues v=new ContentValues();
        v.put("card_template_name",model.getString("card_name"));
        v.put("question_format",model.getString("front"));v.put("answer_format",model.getString("back"));
        if(context.getContentResolver().update(template,v,null,null)!=1)throw new IllegalStateException("Template setup incomplete");
        try(Cursor c=reader.query("models/"+id+"/templates/0",new String[]{"question_format","answer_format"},null)){
            if(!c.moveToFirst()||!model.getString("front").equals(c.getString(c.getColumnIndexOrThrow("question_format")))
                ||!model.getString("back").equals(c.getString(c.getColumnIndexOrThrow("answer_format"))))
                throw new IllegalStateException("Template verification failed");
        }
        return true;
    }
}
