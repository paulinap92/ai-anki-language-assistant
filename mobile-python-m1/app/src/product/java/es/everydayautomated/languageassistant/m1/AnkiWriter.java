package es.everydayautomated.languageassistant.m1;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import org.json.*;

/** Insert only, through the documented deck-aware bulkInsert contract.
 * Never update existing notes, delete notes or change note types.
 */
final class AnkiWriter {
    private final Context context;
    private final AnkiReader reader;
    AnkiWriter(Context c){context=c.getApplicationContext();reader=new AnkiReader(context);}
    void verifyDeck(long deckId)throws Exception{
        reader.requireAccess();
        try(Cursor c=reader.query("decks",new String[]{"deck_id","deck_dyn"},null)){
            int id=c.getColumnIndexOrThrow("deck_id"),dyn=c.getColumnIndexOrThrow("deck_dyn");
            while(c.moveToNext())if(c.getLong(id)==deckId){
                String filtered=c.getString(dyn);
                if(!"0".equals(filtered)&&!"false".equalsIgnoreCase(filtered))throw new IllegalStateException("Filtered or unknown deck");
                return;
            }
        }
        throw new IllegalStateException("Deck no longer exists");
    }
    static ContentValues valuesFor(JSONObject row)throws Exception{
        JSONArray fields=row.getJSONArray("fields");
        StringBuilder joined=new StringBuilder();
        for(int i=0;i<fields.length();i++){
            String value=fields.getString(i);
            if(value.indexOf(31)>=0)throw new IllegalArgumentException("Invalid field separator");
            if(i>0)joined.append((char)31);
            joined.append(value);
        }
        ContentValues v=new ContentValues();
        v.put("mid",row.getLong("model_id"));v.put("flds",joined.toString());
        v.put("tags","language_assistant_mobile");
        return v;
    }
    int add(long deckId,JSONObject row)throws Exception{
        reader.requireAccess();
        Uri uri=Uri.parse("content://"+AnkiReader.AUTHORITY+"/notes").buildUpon()
                .appendQueryParameter("deckId",Long.toString(deckId)).build();
        return context.getContentResolver().bulkInsert(uri,new ContentValues[]{valuesFor(row)});
    }
}
