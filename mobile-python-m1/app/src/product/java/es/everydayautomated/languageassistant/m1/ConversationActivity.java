package es.everydayautomated.languageassistant.m1;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.widget.*;
import android.view.View;
import android.graphics.Color;
import com.chaquo.python.Python;
import com.chaquo.python.PyObject;
import com.chaquo.python.android.AndroidPlatform;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.*;

public class ConversationActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private ProviderSecretStore secrets;
    private SharedPreferences prefs;
    private TextView status, question, feedback;
    private EditText topic, answer;
    private CheckBox cards;
    private LinearLayout content, suggestions;
    private String state="";
    private boolean busy, recording, foreground;
    private WavRecorder recorder;
    private File wav, speechFile;
    private MediaPlayer player;
    private static final int MIC=730;
    private static final String[] KEYS={"text_model","vision_model","stt_model","tts_model","voice"};

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        secrets=new ProviderSecretStore(this);
        prefs=getSharedPreferences("mobile_settings",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(24,18,24,24);content.setBackgroundColor(Color.rgb(248,250,252));
        scroll.addView(content);setContentView(scroll);
        addText("Conversation practice",24);
        addText("Use your selected provider. Start, review, transcribe and listen are explicit API actions; they may incur charges.",14);
        topic=new EditText(this);topic.setHint("Topic");topic.setText("Everyday life");topic.setTag("talk_topic");content.addView(topic);
        cards=new CheckBox(this);cards.setText("Use my approved local cards");content.addView(cards);
        if(getIntent().hasExtra("anki_deck_id")){cards.setChecked(true);cards.setEnabled(false);cards.setText("Use AnkiDroid deck: "+getIntent().getStringExtra("anki_deck_name"));addText("Up to 15 selected deck notes are included as context in your explicit AI request.",14);}
        button("Start conversation (API)","talk_start",this::start);
        status=addText("",14);status.setTag("talk_status");
        question=addText("Start a conversation first.",20);question.setTag("talk_question");
        button("Listen to question (API)","talk_listen",()->speak(question.getText().toString()));
        answer=new EditText(this);answer.setHint("Your answer or editable transcript");answer.setMinLines(3);answer.setTag("talk_answer");content.addView(answer);
        button("Record answer (max 30 s)","talk_record",this::record);
        button("Stop recording","talk_stop",()->{if(recorder!=null)recorder.stop();});
        button("Transcribe recording (API)","talk_transcribe",this::transcribe);
        button("Review answer (API)","talk_review",this::review);
        feedback=addText("",16);feedback.setTag("talk_feedback");
        suggestions=new LinearLayout(this);suggestions.setOrientation(LinearLayout.VERTICAL);content.addView(suggestions);
    }
    private TextView addText(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(Color.rgb(30,41,59));t.setPadding(0,10,0,10);content.addView(t);return t;}
    private void button(String value,String tag,Runnable action){Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTag(tag);content.addView(b);b.setOnClickListener(v->action.run());}
    private static synchronized PyObject runtime(android.content.Context ctx){
        if(!Python.isStarted())Python.start(new AndroidPlatform(ctx.getApplicationContext()));
        return Python.getInstance().getModule("m2_bridge.conversation_runtime");
    }
    private String language(){return prefs.getString("language","Spanish");}
    private interface Operation{String call(PyObject py,String config,String key)throws Exception;}
    private interface Success{void accept(String result)throws Exception;}
    private void api(String message,Operation operation,Success success){
        if(busy||recording)return;
        busy=true;status.setText(message);
        worker.submit(()->{
            String result=null;
            try{
                ProviderSecretStore.Credential credential=secrets.load();
                if(credential==null||!credential.provider.equals(prefs.getString("provider","Gemini")))throw new IllegalStateException();
                JSONObject cfg=new JSONObject().put("provider",credential.provider);
                for(String key:KEYS)cfg.put(key,prefs.getString(credential.provider+"_"+key,""));
                result=operation.call(runtime(this),cfg.toString(),credential.apiKey);
            }catch(Exception ignored){}
            final String output=result;
            runOnUiThread(()->{
                busy=false;if(isDestroyed()||isFinishing()||!foreground)return;
                if(output==null){status.setText("Operation failed. Check API key, model settings and connectivity.");return;}
                try{status.setText("");success.accept(output);}catch(Exception ignored){status.setText("Could not display result.");}
            });
        });
    }
    private void start(){
        String value=topic.getText().toString().trim();boolean useCards=cards.isChecked();
        if(value.isEmpty()||value.length()>500){status.setText("Enter a topic.");return;}
        api("Starting…",(py,c,k)->{
            long deck=getIntent().getLongExtra("anki_deck_id",-1L);
            String external=deck>=0?new AnkiReader(this).readDeck(deck):"";
            return py.callAttr("start",c,k,value,language(),getFilesDir().getAbsolutePath(),useCards,external).toString();
        },
            output->{state=output;question.setText(new JSONObject(state).getString("question"));answer.setText("");feedback.setText("");suggestions.removeAllViews();});
    }
    private void review(){
        if(state.isEmpty()){status.setText("Start a conversation first.");return;}
        String value=answer.getText().toString().trim(), previous=state;
        if(value.isEmpty()||value.length()>4000){status.setText("Enter an answer.");return;}
        api("Reviewing…",(py,c,k)->py.callAttr("review",c,k,previous,value,prefs.getString("level","C1"),prefs.getString("support","Polish")).toString(),
            output->{
                JSONObject result=new JSONObject(output), f=result.getJSONObject("feedback");
                state=result.getJSONObject("state").toString();
                StringBuilder display=new StringBuilder();
                for(String key:new String[]{"feedback","corrected_version","advanced_answer","tutor_reply","mini_practice"}){
                    String text=f.optString(key);if(!text.isEmpty())display.append(key.replace('_',' ')).append(":\n").append(text).append("\n\n");
                }
                JSONArray corrections=f.optJSONArray("corrections");
                if(corrections!=null)for(int i=0;i<corrections.length();i++){
                    JSONObject correction=corrections.getJSONObject(i);
                    display.append(correction.optString("original")).append(" → ").append(correction.optString("correction")).append("\n").append(correction.optString("explanation")).append("\n\n");
                }
                JSONArray cues=f.optJSONArray("expressions_to_use_next");
                if(cues!=null&&cues.length()>0)display.append("Try next: ").append(cues).append("\n");
                feedback.setText(display.toString());suggestions.removeAllViews();
                for(String key:new String[]{"suggested_vocabulary","new_flashcard_candidates"}){
                    JSONArray values=f.optJSONArray(key);if(values==null)continue;
                    for(int i=0;i<Math.min(values.length(),12);i++){
                        String candidate=values.optString(i);
                        if(candidate.isEmpty())continue;
                        Button b=new Button(this);b.setAllCaps(false);b.setText("Create card: "+candidate);suggestions.addView(b);
                        b.setOnClickListener(v->{if(busy||recording)return;setResult(RESULT_OK,new android.content.Intent().putExtra("imported_text",candidate));finish();});
                    }
                }
                question.setText(result.getJSONObject("state").getString("question"));
                if(f.optBoolean("should_advance"))answer.setText("");else status.setText("Try answering the same question again.");
            });
    }
    private void record(){
        if(busy||recording)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
        }
        releasePlayer();
        if(wav!=null){wav.delete();wav=null;}
        WavRecorder local=new WavRecorder();recorder=local;recording=true;
        status.setText("Recording locally… stop when finished (max 30 seconds).");
        worker.submit(()->{
            File file=null;boolean ok=false;
            try{file=File.createTempFile("answer-",".wav",getCacheDir());local.capture(file);ok=true;}catch(Exception ignored){}
            final File path=file;final boolean ready=ok;
            runOnUiThread(()->{
                recording=false;recorder=null;
                if(!ready||!foreground||isDestroyed()||isFinishing()){if(path!=null)path.delete();if(foreground&&!isDestroyed())status.setText("Recording unavailable.");return;}
                wav=path;status.setText("Recording ready. Press Transcribe to send it to your provider.");
            });
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==MIC)status.setText(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED?"Microphone enabled. Press Record.":"Microphone permission denied.");
    }
    private void transcribe(){
        if(busy||recording||wav==null){status.setText("Finish a recording first.");return;}
        File path=wav;String context=question.getText().toString();
        api("Transcribing…",(py,c,k)->py.callAttr("transcribe",c,k,path.getAbsolutePath(),language(),context).toString(),
            output->{answer.setText(output);status.setText("Check the transcript before submitting.");});
    }
    private void speak(String text){
        if(state.isEmpty()||busy||recording)return;
        releasePlayer();
        api("Generating audio…",(py,c,k)->py.callAttr("speech",c,k,text,language(),getCacheDir().getAbsolutePath()).toString(),
            path->{
                speechFile=new File(path);player=new MediaPlayer();player.setDataSource(path);
                player.setOnCompletionListener(p->releasePlayer());
                player.setOnErrorListener((p,a,b)->{releasePlayer();return true;});
                player.setOnPreparedListener(p->{if(foreground)p.start();else releasePlayer();});
                player.prepareAsync();
            });
    }
    private void releasePlayer(){if(player!=null){player.release();player=null;}if(speechFile!=null){speechFile.delete();speechFile=null;}}
    @Override protected void onResume(){super.onResume();foreground=true;}
    @Override protected void onPause(){foreground=false;if(recorder!=null)recorder.stop();releasePlayer();super.onPause();}
    @Override protected void onDestroy(){if(recorder!=null)recorder.stop();if(wav!=null)wav.delete();releasePlayer();worker.shutdown();super.onDestroy();}
}
