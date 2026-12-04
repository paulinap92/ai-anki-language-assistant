package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import java.io.File;
import android.os.Bundle;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.PyObject;
import com.chaquo.python.android.AndroidPlatform;
import java.util.concurrent.*;
import java.util.*;
import org.json.*;

public class AnkiExportActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout body, cards, preview;
    private TextView status;
    private final LinkedHashMap<Long,CheckBox> selections=new LinkedHashMap<>();
    private boolean busy;
    private long deck;
    private String deckName,folder;
    private int page;
    private JSONArray local=new JSONArray();
    private final LinkedHashSet<Long> selected=new LinkedHashSet<>();
    private String plan,plannedIds;
    private CheckBox includeAudio;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);deck=getIntent().getLongExtra("anki_deck_id",-1L);
        deckName=getIntent().getStringExtra("anki_deck_name");folder=getFilesDir().getAbsolutePath();
        ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(24,16,24,24);scroll.addView(body);setContentView(scroll);
        text(body,"Export approved cards",24);
        text(body,"Destination: "+deckName+". Existing compatible note types only. Optional example audio uses your selected AI provider. No updates or deletions of existing notes.",16);
        status=text(body,"",14);status.setTag("export_status");
        includeAudio=new CheckBox(this);includeAudio.setText("Generate and attach example audio (paid API may apply)");includeAudio.setTag("export_audio");body.addView(includeAudio);
        cards=new LinearLayout(this);cards.setOrientation(LinearLayout.VERTICAL);body.addView(cards);
        preview=new LinearLayout(this);preview.setOrientation(LinearLayout.VERTICAL);body.addView(preview);
        button(body,"Load approved local cards","export_load",this::load);
    }
    private TextView text(LinearLayout parent,String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setPadding(0,8,0,8);parent.addView(t);return t;}
    private void button(LinearLayout parent,String label,String tag,Runnable r){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTag(tag);parent.addView(b);b.setOnClickListener(v->{if(!busy)r.run();});}
    private PyObject module(String name){if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));return Python.getInstance().getModule(name);}
    private interface Job{String call()throws Exception;}
    private interface Result{void accept(String value)throws Exception;}
    private void task(String msg,Job job,Result result){
        if(busy)return;busy=true;status.setText(msg);
        worker.submit(()->{String value=null;try{value=job.call();}catch(Exception ignored){}
            final String output=value;runOnUiThread(()->{
                busy=false;if(isDestroyed()||isFinishing())return;
                if(output==null){status.setText("Operation failed. Check AnkiDroid access and compatible note types. Refresh before retrying.");return;}
                try{status.setText("");result.accept(output);}catch(Exception e){status.setText("Could not display result.");}
            });});
    }
    private void load(){
        task("Loading approved local cards…",()->module("m2_bridge.local_library").callAttr("list_cards",folder).toString(),raw->{
            local=new JSONArray(raw);selected.clear();page=0;invalidatePlan();renderCards();
        });
    }
    private void invalidatePlan(){plan=null;plannedIds=null;preview.removeAllViews();}
    private void renderCards()throws Exception{
        cards.removeAllViews();selections.clear();
        text(cards,local.length()+" approved local cards",19);
        button(cards,"Select all approved cards","export_all",()->{
            try{for(int i=0;i<local.length();i++)selected.add(local.getJSONObject(i).getLong("note"));invalidatePlan();renderCards();}catch(Exception ignored){}
        });
        button(cards,"Clear selection","export_clear",()->{selected.clear();invalidatePlan();try{renderCards();}catch(Exception ignored){}});
        int start=page*50,end=Math.min(start+50,local.length());
        text(cards,"Selected: "+selected.size()+" · showing "+(local.length()==0?0:start+1)+"–"+end,14);
        if(page>0)button(cards,"Previous","export_prev",()->{page--;try{renderCards();}catch(Exception ignored){}});
        if(end<local.length())button(cards,"Next","export_next",()->{page++;try{renderCards();}catch(Exception ignored){}});
        for(int i=start;i<end;i++){
            JSONObject row=local.getJSONObject(i),card=row.getJSONObject("card");long id=row.getLong("note");
            CheckBox cb=new CheckBox(this);cb.setText(card.optString("word_or_phrase",card.optString("target",card.optString("structure")))+" · "+card.optString("target_language"));
            cb.setChecked(selected.contains(id));cards.addView(cb);selections.put(id,cb);
            cb.setOnCheckedChangeListener((v,checked)->{if(checked)selected.add(id);else selected.remove(id);invalidatePlan();});
        }
        button(cards,"Check duplicates and preview","export_preview",()->{
            if(selected.isEmpty()){status.setText("Select cards first.");return;}
            final String ids=new JSONArray(selected).toString();
            task("Checking existing Anki notes…",()->buildPlan(ids),raw->renderPlan(ids,raw));
        });
    }
    private String buildPlan(String ids)throws Exception{
        new AnkiWriter(this).verifyDeck(deck);
        AnkiReader reader=new AnkiReader(this);
        return module("m2_bridge.anki_export").callAttr("plan",folder,ids,reader.modelSchemas(),reader.readSupportedCollection()).toString();
    }
    private void renderPlan(String ids,String raw)throws Exception{
        preview.removeAllViews();plan=raw;plannedIds=ids;
        JSONObject report=new JSONObject(raw);JSONArray ready=report.getJSONArray("ready"),skipped=report.getJSONArray("skipped");
        text(preview,ready.length()+" new · "+skipped.length()+" skipped",20);
        for(int i=0;i<Math.min(skipped.length(),50);i++){
            JSONObject row=skipped.getJSONObject(i);text(preview,row.getString("target")+" — "+row.getString("reason"),14);
        }
        if(skipped.length()>50)text(preview,"Additional skipped items: "+(skipped.length()-50),14);
        if(ready.length()==0)return;
        button(preview,"Confirm export "+ready.length()+" new cards","export_confirm",()->{
            if(plan==null||plannedIds==null)return;
            final String expected=plan,selection=plannedIds;
            final boolean audio=includeAudio.isChecked();
            new AlertDialog.Builder(this).setTitle("Add new notes to "+deckName+"?")
                .setMessage("Add "+ready.length()+" notes "+(audio?"with up to one TTS request per card":"without audio")+". Existing notes and note types will not be changed. The app will check for changes again before inserting.")
                .setNegativeButton("Cancel",null).setPositiveButton("Export",(d,w)->{
                    invalidatePlan();
                    task("Exporting confirmed new cards…",()->{
                        String fresh=buildPlan(selection);
                        if(!new JSONObject(expected).toString().equals(new JSONObject(fresh).toString()))return "changed";
                        JSONArray rows=new JSONObject(fresh).getJSONArray("ready");
                        AnkiWriter writer=new AnkiWriter(this);
                        int added=0;
                        ProviderSecretStore.Credential cred=null;String cfg="";
                        if(audio){
                            SharedPreferences prefs=getSharedPreferences("mobile_settings",MODE_PRIVATE);
                            cred=new ProviderSecretStore(this).load();
                            if(cred==null||!cred.provider.equals(prefs.getString("provider","Gemini")))throw new IllegalStateException("Configure provider first");
                            JSONObject config=new JSONObject().put("provider",cred.provider);
                            for(String key:new String[]{"text_model","vision_model","stt_model","tts_model","voice"})config.put(key,prefs.getString(cred.provider+"_"+key,""));
                            cfg=config.toString();
                            for(int i=0;i<rows.length();i++){
                                JSONObject row=rows.getJSONObject(i);JSONArray schema=row.getJSONArray("schema");boolean hasAudio=false;
                                for(int j=0;j<schema.length();j++)if(schema.getString(j).equals("Audio")||schema.getString(j).equals("ExampleAudio"))hasAudio=true;
                                if(!hasAudio||row.optString("speech_text").trim().isEmpty())throw new IllegalStateException("Audio requires example and destination audio field");
                            }
                        }
                        for(int i=0;i<rows.length();i++){
                            if(isFinishing()||isDestroyed())break;
                            File generated=null;
                            try{
                                JSONObject row=rows.getJSONObject(i);
                                if(audio){
                                    String dir=new File(getCacheDir(),"anki_audio_export").getAbsolutePath();
                                    generated=new File(module("m2_bridge.conversation_runtime").callAttr("speech",cfg,cred.apiKey,row.getString("speech_text"),row.getString("language"),dir).toString());
                                    String name=new AnkiMediaTransfer(this).transfer(generated);
                                    row=new JSONObject(module("m2_bridge.anki_export").callAttr("with_audio",row.toString(),name,cfg).toString());
                                }
                                if(writer.add(deck,row)!=1)break;added++;
                            }catch(Exception failure){break;}
                            finally{if(generated!=null)generated.delete();}
                        }
                        return "Added "+added+" of "+rows.length()+". Refresh preview before any retry; already-added notes are checked again.";
                    },result->status.setText("changed".equals(result)?"Collection or selection changed. Generate a new preview.":result));
                }).show();
        });
    }
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
