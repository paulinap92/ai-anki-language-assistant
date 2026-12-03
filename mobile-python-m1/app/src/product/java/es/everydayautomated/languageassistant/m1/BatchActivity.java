package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.PyObject;
import com.chaquo.python.android.AndroidPlatform;
import java.util.concurrent.*;
import java.util.*;
import org.json.*;

public class BatchActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout body,review,queue;
    private TextView status;
    private EditText source;
    private boolean busy;
    private final java.util.concurrent.atomic.AtomicBoolean pauseRequested=new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean generating;
    private Button pauseButton;
    private int queuePage=0;
    private static final int PAGE_SIZE=50;
    private final ArrayList<CheckBox> selections=new ArrayList<>();
    private final ArrayList<JSONObject> candidates=new ArrayList<>();
    private final LinkedHashMap<String,CheckBox> queued=new LinkedHashMap<>();
    private SharedPreferences prefs;
    private String folder;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("mobile_settings",MODE_PRIVATE);folder=getFilesDir().getAbsolutePath();
        ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(24,16,24,24);scroll.addView(body);setContentView(scroll);
        text(body,"Batch · candidate review",24);
        text(body,"Paste a list (one item per line), target | example, or lesson text. Extract and select candidates before adding them to the local queue.",15);
        source=new EditText(this);source.setMinLines(5);source.setTag("batch_source");body.addView(source);
        Spinner mode=new Spinner(this);mode.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Vocabulary","Provided examples","Grammar","Smart vocabulary","Smart grammar import","Mixed"}));body.addView(mode);
        status=text(body,"",14);
        pauseButton=new Button(this);pauseButton.setText("Pause generation");pauseButton.setTag("batch_pause");pauseButton.setEnabled(false);body.addView(pauseButton);
        pauseButton.setOnClickListener(v->{pauseRequested.set(true);pauseButton.setEnabled(false);status.setText("Pausing after the current request…");});
        button(body,"Prepare manual list","batch_manual",()->{
            int i=mode.getSelectedItemPosition();String value=source.getText().toString();
            if(i>2){status.setText("Choose Vocabulary, Provided examples or Grammar for a manual list.");return;}
            task("Preparing…",()->py().callAttr("manual_candidates",value,new String[]{"vocabulary","provided_example","grammar"}[i]).toString(),this::renderCandidates);
        });
        button(body,"Extract candidates (API)","batch_extract",()->{
            String value=source.getText().toString(),m=mode.getSelectedItem().toString();
            if(m.equals("Provided examples")||m.equals("Grammar"))m=m.equals("Grammar")?"Smart grammar import":"Mixed";
            String selected=m;
            confirm("Send selected text to the configured AI provider for extraction?",()->task("Extracting…",()->provider((c,k)->
                py().callAttr("extract",c,k,value,lang(),support(),selected).toString()),this::renderCandidates));
        });
        review=new LinearLayout(this);review.setOrientation(LinearLayout.VERTICAL);body.addView(review);
        queue=new LinearLayout(this);queue.setOrientation(LinearLayout.VERTICAL);body.addView(queue);refresh();
    }
    private TextView text(LinearLayout parent,String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setPadding(0,8,0,8);parent.addView(t);return t;}
    private void button(LinearLayout parent,String label,String tag,Runnable r){Button b=new Button(this);b.setText(label);b.setTag(tag);b.setAllCaps(false);parent.addView(b);b.setOnClickListener(v->{if(!busy)r.run();});}
    private PyObject py(){if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));return Python.getInstance().getModule("m2_bridge.batch_runtime");}
    private String lang(){return prefs.getString("language","Spanish");}
    private String support(){return prefs.getString("support","Polish");}
    private interface Job{String call()throws Exception;}
    private interface Result{void accept(String value)throws Exception;}
    private interface Api{String call(String config,String key)throws Exception;}
    private String provider(Api call)throws Exception{
        ProviderSecretStore.Credential cred=new ProviderSecretStore(this).load();
        if(cred==null||!cred.provider.equals(prefs.getString("provider","Gemini")))throw new IllegalStateException();
        JSONObject c=new JSONObject().put("provider",cred.provider);
        for(String k:new String[]{"text_model","vision_model","stt_model","tts_model","voice"})c.put(k,prefs.getString(cred.provider+"_"+k,""));
        return call.call(c.toString(),cred.apiKey);
    }
    private void task(String msg,Job job,Result result){
        if(busy)return;busy=true;status.setText(msg);
        worker.submit(()->{String value=null;try{value=job.call();}catch(Exception ignored){}
            final String output=value;runOnUiThread(()->{
                busy=false;if(isFinishing()||isDestroyed())return;
                if(output==null){status.setText("Operation failed. Check input, provider and connection.");return;}
                try{status.setText("");result.accept(output);}catch(Exception e){status.setText("Could not display result.");}
            });});
    }
    private void confirm(String message,Runnable action){new AlertDialog.Builder(this).setTitle("Confirm").setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->action.run()).show();}
    private void renderCandidates(String raw)throws Exception{
        review.removeAllViews();selections.clear();candidates.clear();JSONArray list=new JSONArray(raw);
        text(review,list.length()+" candidates · select to queue",20);
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            CheckBox cb=new CheckBox(this);cb.setText(row.getString("kind")+" · "+row.optString("target")+"\n"+row.optString("sentence")+"\n"+row.optString("source_rule"));
            review.addView(cb);selections.add(cb);candidates.add(row);
        }
        button(review,"Select all","batch_select_all",()->{for(CheckBox cb:selections)cb.setChecked(true);});
        button(review,"Add selected to queue","batch_enqueue",()->{
            JSONArray selected=new JSONArray();for(int i=0;i<selections.size();i++)if(selections.get(i).isChecked())selected.put(candidates.get(i));
            if(selected.length()==0){status.setText("Select candidates first.");return;}
            task("Saving queue…",()->py().callAttr("enqueue",folder,selected.toString(),lang(),support()).toString(),value->{
                review.removeAllViews();selections.clear();candidates.clear();status.setText(value);refresh();
            });
        });
    }
    private void refresh(){task("Loading queue…",()->py().callAttr("list_queue",folder).toString(),this::renderQueue);}
    private void renderQueue(String raw)throws Exception{
        queue.removeAllViews();queued.clear();JSONArray rows=new JSONArray(raw);
        JSONArray allPending=new JSONArray();
        int drafts=0,errors=0;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String state=row.getString("status");
            if(state.equals("draft"))drafts++;else if(state.equals("pending")||state.equals("error"))allPending.put(row.getString("id"));
            if(state.equals("error"))errors++;
        }
        text(queue,"Queue · "+rows.length()+" total · "+drafts+" drafts · "+errors+" errors",20);
        queuePage=Math.max(0,Math.min(queuePage,Math.max(0,(rows.length()-1)/PAGE_SIZE)));
        int start=queuePage*PAGE_SIZE,end=Math.min(start+PAGE_SIZE,rows.length());
        text(queue,"Showing "+(rows.length()==0?0:start+1)+"–"+end+" of "+rows.length(),14);
        if(start>0)button(queue,"Previous page","queue_previous",()->{queuePage--;try{renderQueue(raw);}catch(Exception ignored){}});
        if(end<rows.length())button(queue,"Next page","queue_next",()->{queuePage++;try{renderQueue(raw);}catch(Exception ignored){}});
        button(queue,"Generate all pending / retry (API)","batch_generate_all",()->startGeneration(allPending));
        for(int i=start;i<end;i++){
            JSONObject row=rows.getJSONObject(i);String id=row.getString("id"),state=row.getString("status");
            CheckBox cb=new CheckBox(this);cb.setText(state+" · "+row.getString("kind")+" · "+row.optString("target")+"\n"+row.optString("sentence"));
            cb.setEnabled(!state.equals("draft"));queue.addView(cb);queued.put(id,cb);
            button(queue,"Remove queue item","remove_"+id,()->confirm("Remove this queue row? Saved drafts are retained.",()->task("Removing…",()->py().callAttr("remove",folder,id).toString(),v->refresh())));
        }
        button(queue,"Generate selected on this page (API)","batch_generate",()->{
            JSONArray ids=new JSONArray();
            for(Map.Entry<String,CheckBox> entry:queued.entrySet())if(entry.getValue().isEnabled()&&entry.getValue().isChecked())ids.put(entry.getKey());
            startGeneration(ids);
        });
        text(queue,"Open Drafts to review generated cards. Pause or leave this screen to stop after the current request. Resume pending items explicitly.",15);
    }
    private void startGeneration(JSONArray ids){
        if(busy||ids.length()==0){status.setText("Select pending or failed items first.");return;}
        confirm("Generate "+ids.length()+" cards? Up to one generation call per item, plus SDK retries. Pause at any time. No automatic approval.",()->{
            if(busy)return;
            pauseRequested.set(false);generating=true;pauseButton.setEnabled(true);
            task("Generating 0 / "+ids.length(),()->{
                try{
                    return provider((cfg,key)->{
                        int done=0;
                        for(int n=0;n<ids.length()&&!pauseRequested.get();n++){
                            JSONObject result=new JSONObject(py().callAttr("generate_one",folder,cfg,key,ids.getString(n)).toString());
                            if(!"draft".equals(result.getString("status")))break;
                            final int count=++done;
                            runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()&&!pauseRequested.get())status.setText("Generated "+count+" / "+ids.length());});
                        }
                        return py().callAttr("list_queue",folder).toString();
                    });
                }finally{
                    generating=false;
                    runOnUiThread(()->{if(!isDestroyed())pauseButton.setEnabled(false);});
                }
            },raw->{renderQueue(raw);status.setText(pauseRequested.get()?"Paused. Resume pending items when ready.":"Run ended. Review queue status.");});
        });
    }
    @Override protected void onStop(){if(generating)pauseRequested.set(true);super.onStop();}
    @Override protected void onDestroy(){pauseRequested.set(true);worker.shutdown();super.onDestroy();}
}
