package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.app.AlertDialog;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import org.json.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class AnkiActivity extends Activity {
    private static final int ACCESS=821;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Spinner decks;
    private TextView status;
    private Button practice,talk,export,templates;
    private boolean loading;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(24,16,24,24);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);setContentView(scroll);
        TextView title=new TextView(this);title.setText("AnkiDroid");title.setTextSize(24);body.addView(title);
        TextView desc=new TextView(this);desc.setText("Read notes directly from your installed AnkiDroid. Export only explicitly approved local cards after checking duplicate notes and confirming the destination. Existing notes are not edited.");body.addView(desc);
        status=new TextView(this);status.setTag("anki_status");body.addView(status);
        Button connect=new Button(this);connect.setText("Connect / refresh decks");connect.setTag("anki_connect");body.addView(connect);connect.setOnClickListener(v->connect());
        decks=new Spinner(this);decks.setTag("anki_decks");body.addView(decks);
        practice=new Button(this);practice.setText("Practice from selected deck");practice.setTag("anki_practice");body.addView(practice);
        talk=new Button(this);talk.setText("Conversation from selected deck");talk.setTag("anki_talk");body.addView(talk);
        export=new Button(this);export.setText("Export approved cards");export.setTag("anki_export");body.addView(export);
        export.setOnClickListener(v->launch(AnkiExportActivity.class));
        templates=new Button(this);templates.setText("Install missing original note types");templates.setTag("anki_templates");body.addView(templates);
        templates.setOnClickListener(v->installTemplates());templates.setEnabled(false);
        practice.setEnabled(false);talk.setEnabled(false);export.setEnabled(false);
        practice.setOnClickListener(v->launch(LearningActivity.class));talk.setOnClickListener(v->launch(ConversationActivity.class));
        status.setText("Press Connect to grant access and list decks.");
    }
    private void connect(){
        if(loading)return;
        if(!AnkiReader.available(this)){status.setText("Install/open AnkiDroid and enable its API in settings if required.");return;}
        if(!AnkiReader.permitted(this)){requestPermissions(new String[]{AnkiReader.PERMISSION},ACCESS);return;}
        refresh();
    }
    private void refresh(){
        loading=true;practice.setEnabled(false);talk.setEnabled(false);export.setEnabled(false);templates.setEnabled(false);status.setText("Reading decks…");
        worker.submit(()->{
            List<AnkiReader.Deck> result=null;
            try{result=new AnkiReader(this).decks();}catch(Exception ignored){}
            final List<AnkiReader.Deck> list=result;
            runOnUiThread(()->{
                loading=false;if(isDestroyed()||isFinishing())return;
                if(list==null){status.setText("Cannot read AnkiDroid. Check permission and API settings.");return;}
                ArrayAdapter<AnkiReader.Deck> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,list);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);decks.setAdapter(adapter);
                status.setText(list.size()+" decks. Choose the deck matching your learning language. Parent decks can include subdecks.");
                practice.setEnabled(!list.isEmpty());talk.setEnabled(!list.isEmpty());export.setEnabled(!list.isEmpty());templates.setEnabled(!list.isEmpty());
            });
        });
    }
    private void launch(Class<?> activity){
        if(loading||!(decks.getSelectedItem() instanceof AnkiReader.Deck))return;
        AnkiReader.Deck deck=(AnkiReader.Deck)decks.getSelectedItem();
        startActivity(new Intent(this,activity).putExtra("anki_deck_id",deck.id).putExtra("anki_deck_name",deck.name));
    }
    private void installTemplates(){
        if(loading||!(decks.getSelectedItem() instanceof AnkiReader.Deck))return;
        AnkiReader.Deck deck=(AnkiReader.Deck)decks.getSelectedItem();
        new AlertDialog.Builder(this).setTitle("Install original missing note types?")
            .setMessage("Creates only missing AI Vocabulary / Grammar Light Card types with the desktop fields, HTML and CSS. Default deck: "+deck.name+". Existing types are never changed. If setup is interrupted, inspect the new type in AnkiDroid before using it.")
            .setNegativeButton("Cancel",null).setPositiveButton("Install",(d,w)->{
                if(loading)return;loading=true;status.setText("Installing missing types…");
                worker.submit(()->{
                    int installed=0;boolean ok=true;
                    try{
                        if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));
                        AnkiReader reader=new AnkiReader(this);
                        String raw=Python.getInstance().getModule("m2_bridge.anki_templates").callAttr("missing_templates",reader.modelSchemas()).toString();
                        JSONArray models=new JSONArray(raw);AnkiTemplateInstaller installer=new AnkiTemplateInstaller(this);
                        for(int i=0;i<models.length();i++)if(installer.install(models.getJSONObject(i),deck.id))installed++;
                    }catch(Exception e){ok=false;}
                    final int count=installed;final boolean success=ok;
                    runOnUiThread(()->{
                        loading=false;if(isDestroyed()||isFinishing())return;
                        status.setText(success?"Installed "+count+" missing original types. Existing types unchanged.":"Verified "+count+" new types before failure. Inspect any partly created type in AnkiDroid; no existing type was edited.");
                    });
                });
            }).show();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==ACCESS){if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)refresh();else status.setText("Permission denied. Local learning remains available.");}
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
