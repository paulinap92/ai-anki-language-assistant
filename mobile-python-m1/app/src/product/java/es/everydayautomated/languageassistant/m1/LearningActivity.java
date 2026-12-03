package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.view.View;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.PyObject;
import com.chaquo.python.android.AndroidPlatform;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

public class LearningActivity extends Activity {
    private static final int PICK_FILE = 410, PICK_IMAGE = 412;
    private static final int BLUE = Color.rgb(27, 76, 116);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout body, nav;
    private TextView status;
    private boolean busy;
    private String current = "Home";
    private JSONObject review;
    private String reviewKind;
    private JSONArray questions = new JSONArray();
    private int questionIndex, correct;
    private final java.util.LinkedHashMap<String,String> mistakes = new java.util.LinkedHashMap<>();
    private MediaPlayer player;
    private File audioFile;
    private String importedText = "";
    private String folder;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        folder = getFilesDir().getAbsolutePath();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245,248,251));
        TextView header = new TextView(this);
        header.setText("Language Assistant");
        header.setTextColor(Color.WHITE);
        header.setBackgroundColor(BLUE);
        header.setTextSize(24);
        header.setTypeface(null, Typeface.BOLD);
        header.setPadding(dp(20),dp(18),dp(20),dp(18));
        root.addView(header);
        HorizontalScrollView bar = new HorizontalScrollView(this);
        nav = new LinearLayout(this);
        for (String page : new String[]{"Home","Review","Cards","Practice","Import"}) {
            Button button = new Button(this);
            button.setText(page);
            button.setAllCaps(false);
            button.setTag("nav_"+page);
            button.setOnClickListener(v -> { if (!busy) show(page); });
            nav.addView(button);
        }
        bar.addView(nav);
        root.addView(bar);
        status = new TextView(this);
        status.setTextColor(BLUE);
        status.setPadding(dp(16),dp(8),dp(16),dp(8));
        status.setText("Local workspace • no API traffic");
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),dp(12),dp(18),dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        show(getIntent().hasExtra("anki_deck_id")?"Practice":"Home");
    }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private void heading(String text) {
        TextView view = new TextView(this);
        view.setText(text); view.setTextSize(23); view.setTextColor(BLUE);
        view.setTypeface(null,Typeface.BOLD); body.addView(view);
    }
    private TextView text(String value) {
        TextView view = new TextView(this);
        view.setText(value); view.setTextColor(Color.DKGRAY); view.setTextSize(16);
        view.setTextIsSelectable(true);
        view.setPadding(0,dp(8),0,dp(8)); body.addView(view); return view;
    }
    private EditText field(String hint, String initial, String tag, int lines) {
        EditText edit = new EditText(this);
        edit.setHint(hint); edit.setText(initial); edit.setTag(tag);
        edit.setMinLines(lines);
        if(lines == 1) edit.setSingleLine(true);
        else edit.setGravity(android.view.Gravity.TOP);
        body.addView(edit,new LinearLayout.LayoutParams(-1,-2)); return edit;
    }
    private Button action(String label, String tag, Runnable run) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTag(tag);
        b.setOnClickListener(v -> {if(!busy) run.run();});
        body.addView(b,new LinearLayout.LayoutParams(-1,-2)); return b;
    }
    private PyObject module(String name) {
        if(!Python.isStarted()) Python.start(new AndroidPlatform(getApplicationContext()));
        return Python.getInstance().getModule(name);
    }
    private interface Job { String call() throws Exception; }
    private interface Result { void accept(String value) throws Exception; }
    private void task(String message, Job job, Result result) {
        if(busy) return;
        busy=true;
        status.setText(message);
        worker.submit(() -> {
            try {
                String value=job.call();
                runOnUiThread(() -> {
                    if(isDestroyed()) return;
                    busy=false;
                    try {status.setText("Ready"); result.accept(value);}
                    catch(Exception ex){status.setText("Could not display result.");}
                });
            } catch(Exception ex) {
                runOnUiThread(() -> {
                    if(isDestroyed()) return;
                    busy=false;
                    // Do not dump raw provider data or exception contents.
                    status.setText("Operation failed. Check the input, format or duplicate card.");
                });
            }
        });
    }
    private void show(String page) {
        releaseAudio(); current=page; body.removeAllViews();
        switch(page) {
            case "Review": showReview(); break;
            case "Cards": showCards(); break;
            case "Practice": showPractice(); break;
            case "Import": showImport(); break;
            default:
                heading("Your language workspace");
                text("Original Python engine • native Android interface");
                text("Import material, review validated cards and practise from your approved local collection. Change your profile in the main Settings screen.");
                action("Back to Create & Settings","home_create",this::finish);
                action("Review a card","home_review",()->show("Review"));
                action("Start practice","home_practice",()->show("Practice"));
                text("Most tools run locally. Listening and image OCR use the selected AI provider only after an explicit action. AnkiDroid integration comes later.");
        }
    }
    private void showReview() {
        heading("Review & approve");
        text("Validate a vocabulary or grammar response using the original Python parser. No card is saved automatically.");
        Spinner kind=new Spinner(this);
        kind.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"vocabulary","grammar"}));
        body.addView(kind);
        EditText raw=field("Paste generated card JSON", "", "raw_card", 5);
        action("Validate card","validate_card",()->{
            String type=kind.getSelectedItem().toString();
            String input=raw.getText().toString();
            task("Validating…",()->{
                String saved=module("m2_bridge").callAttr("read_profile",folder).toString();
                JSONObject profile="null".equals(saved)?new JSONObject():new JSONObject(saved);
                String lang=profile.optString("learning_language"), support=profile.optString("support_language");
                return type.equals("vocabulary")
                    ?module("m2_bridge").callAttr("prepare_vocabulary",input,"Manual import","",lang,support,"").toString()
                    :module("m2_bridge").callAttr("prepare_grammar",input,"Manual import",lang,support).toString();
            },
                value->{review=new JSONObject(value);reviewKind=type;show("Review");});
        });
        if(review!=null) {
            JSONObject card=review.optJSONObject("card");
            if(card==null)return;
            heading("Validated draft");
            text(card.optString("word_or_phrase",card.optString("target",card.optString("structure"))));
            text(card.optString("definition",card.optString("meaning")));
            text(card.optString("example",card.optString("sentence")));
            text(card.optString("translation",card.optString("usage")));
            JSONArray warnings=review.optJSONArray("warnings");
            if(warnings!=null && warnings.length()>0) text("Review warnings: "+warnings);
            action("Approve and save locally","approve_card",()->new AlertDialog.Builder(this)
                .setTitle("Approve this card?").setMessage("Save to the local preview collection, not AnkiDroid.")
                .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
                    String type=reviewKind, payload=card.toString();
                    task("Saving approved card…",()->module("m2_bridge.local_library").callAttr("approve",folder,type,payload).toString(),
                        value->{review=null;reviewKind=null;show("Cards");});
                }).show());
            action("Discard draft","discard_card",()->{review=null;reviewKind=null;show("Review");});
        }
    }
    private void showCards() {
        heading("Local collection");
        text("Only explicitly approved cards. AnkiDroid connection comes later.");
        task("Loading cards…",()->module("m2_bridge.local_library").callAttr("list_cards",folder).toString(),value->{
            JSONArray cards=new JSONArray(value);
            text(cards.length()+" approved cards");
            for(int i=0;i<cards.length();i++){
                JSONObject note=cards.getJSONObject(i),card=note.getJSONObject("card");
                int id=note.getInt("note");
                text(card.optString("word_or_phrase",card.optString("target",card.optString("structure")))+" — "+card.optString("translation",card.optString("meaning")));
                action("Remove card "+id,"remove_"+id,()->new AlertDialog.Builder(this)
                    .setTitle("Remove local card?").setNegativeButton("Cancel",null)
                    .setPositiveButton("Remove",(d,w)->task("Removing…",()->module("m2_bridge.local_library").callAttr("remove_card",folder,id).toString(),x->show("Cards"))).show());
            }
        });
    }
    private void showPractice() {
        heading("Practice");
        long deckId=getIntent().getLongExtra("anki_deck_id",-1L);
        text(deckId>=0?"AnkiDroid deck: "+getIntent().getStringExtra("anki_deck_name")+" · read-only. Practice supports AI Vocabulary/Grammar Light Card note types.":"Use approved local cards in your learning language. Listening uses your selected AI provider; other modes are local.");
        Spinner modes=new Spinner(this);
        modes.setTag("practice_mode");
        modes.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Multiple choice","Type the answer","Translation","Grammar recognition","Listening / dictation","Mixed"}));
        body.addView(modes);
        action("New exercise session","start_exercises",()->{
            String mode=new String[]{"choice","typing","translation","grammar","listening","mixed"}[modes.getSelectedItemPosition()];
            task("Preparing questions…",()->{
                String external=deckId>=0?new AnkiReader(this).readDeck(deckId):"";
                return module("m2_bridge.practice_runtime").callAttr("build",folder,language(),mode, (Object)null,20,external).toString();
            },
                value->{questions=new JSONArray(value);questionIndex=0;correct=0;mistakes.clear();renderQuestion();});
        });
    }
    private String language(){return getSharedPreferences("mobile_settings",MODE_PRIVATE).getString("language","Spanish");}
    private interface ProviderJob { String execute(String cfg,String key)throws Exception; }
    private String providerCall(ProviderJob job)throws Exception{
        SharedPreferences prefs=getSharedPreferences("mobile_settings",MODE_PRIVATE);
        ProviderSecretStore.Credential cred=new ProviderSecretStore(this).load();
        if(cred==null||!cred.provider.equals(prefs.getString("provider","Gemini")))throw new IllegalStateException("Select a provider first");
        JSONObject cfg=new JSONObject().put("provider",cred.provider);
        for(String key:new String[]{"text_model","vision_model","stt_model","tts_model","voice"})
            cfg.put(key,prefs.getString(cred.provider+"_"+key,""));
        return job.execute(cfg.toString(),cred.apiKey);
    }
    private void releaseAudio(){
        if(player!=null){player.release();player=null;}
        if(audioFile!=null){audioFile.delete();audioFile=null;}
    }
    private void playQuestion(String value){
        releaseAudio();
        task("Generating speech with your provider…",()->providerCall((cfg,key)->
            module("m2_bridge.conversation_runtime").callAttr("speech",cfg,key,value,language(),getCacheDir().getAbsolutePath()).toString()),path->{
                audioFile=new File(path);player=new MediaPlayer();player.setDataSource(path);
                player.setOnCompletionListener(p->releaseAudio());
                player.setOnErrorListener((p,a,b)->{releaseAudio();return true;});
                player.setOnPreparedListener(p->{if(!isFinishing()&&!isDestroyed()&&hasWindowFocus())p.start();else releaseAudio();});
                player.prepareAsync();
            });
    }
    private void renderQuestion() {
        releaseAudio();body.removeAllViews();heading("Practice");
        if(questionIndex>=questions.length()){
            text(questions.length()==0?"No eligible cards for this exercise mode.":"Score: "+correct+" / "+questions.length());
            if(!mistakes.isEmpty()){
                heading("Review mistakes");
                for(java.util.Map.Entry<String,String> entry:mistakes.entrySet()){
                    String target=entry.getKey(),kind=entry.getValue();
                    action("Review: "+target,"review_mistake_"+target,()->{
                        setResult(RESULT_OK,new Intent().putExtra("imported_text",target).putExtra("generation_kind",kind));finish();
                    });
                }
                text("Review an item in Create to generate an improved draft. Nothing is added automatically.");
            }
            action("New session","restart_practice",()->show("Practice"));return;
        }
        try {
            JSONObject q=questions.getJSONObject(questionIndex);
            text("Question "+(questionIndex+1)+" / "+questions.length());
            text(q.getString("prompt"));
            String audio=q.optString("audio_text");
            if(!audio.isEmpty())action("Listen (API)","listen_exercise",()->playQuestion(audio));
            JSONArray options=q.getJSONArray("options");
            if(options.length()==0){
                EditText entered=field("Your answer","","typed_answer",2);
                action("Check answer","check_answer",()->submitAnswer(q,entered.getText().toString()));
            }else{
                for(int i=0;i<options.length();i++){
                    String option=options.getString(i);
                    action(option,"option_"+i,()->submitAnswer(q,option));
                }
            }
        }catch(JSONException ex){status.setText("Unable to read question.");}
    }
    private void submitAnswer(JSONObject q,String value){
        if(value.trim().isEmpty()){status.setText("Enter an answer.");return;}
        String expected=q.optString("correct_answer");
        task("Checking…",()->module("m2_bridge.practice_runtime").callAttr("check_answer",value,expected).toString(),result->{
            boolean right="True".equalsIgnoreCase(result);
            if(right)correct++;else mistakes.put(q.optString("review_target"),q.optString("review_kind"));
            releaseAudio();body.removeAllViews();heading(right?"Correct!":"Not quite");
            text("Correct answer: "+expected);
            action("Next","next_question",()->{questionIndex++;renderQuestion();});
        });
    }
    private void showImport() {
        heading("Import material");
        text("Read TXT, Markdown, HTML or text PDF locally. Image OCR uses your selected provider only after confirmation.");
        action("Choose image for OCR (API)","pick_image",()->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("image/*");startActivityForResult(i,PICK_IMAGE);
        });
        action("Choose document","pick_file",()->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,PICK_FILE);
        });
        if(!importedText.isEmpty()){
            EditText imported=field("Imported text",importedText,"imported_text",10);
            action("Use selected text in Create","use_imported_text",()->{
                String value=imported.getText().toString();
                int start=imported.getSelectionStart(),end=imported.getSelectionEnd();
                if(start>=0&&end>=0&&start!=end)value=value.substring(Math.min(start,end),Math.max(start,end));
                value=value.trim();
                if(value.isEmpty()||value.length()>4000){status.setText("Select or edit up to 4000 characters.");return;}
                setResult(RESULT_OK,new Intent().putExtra("imported_text",value));
                finish();
            });
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if((request!=PICK_FILE&&request!=PICK_IMAGE)||result!=RESULT_OK||data==null||data.getData()==null)return;
        if(request==PICK_IMAGE){
            android.net.Uri image=data.getData();
            new AlertDialog.Builder(this).setTitle("Send image to your AI provider?")
                .setMessage("Only the selected image will be sent for OCR. This may incur API charges. Review the extracted text before generating cards.")
                .setNegativeButton("Cancel",null).setPositiveButton("OCR",(d,w)->readImage(image)).show();return;
        }
        android.net.Uri uri=data.getData();
        task("Extracting text…",()->{
            String name="";
            try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst())name=c.getString(0);
            }
            int dot=name.lastIndexOf('.');
            String suffix=dot<0?"":name.substring(dot).toLowerCase(java.util.Locale.ROOT);
            if(!java.util.Arrays.asList(".txt",".md",".html",".htm",".pdf").contains(suffix))throw new IOException("Unsupported document");
            File tmp=File.createTempFile("import-",suffix,getCacheDir());
            try {
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){
                    if(in==null)throw new IOException("Cannot read document");
                    byte[] buf=new byte[8192];long total=0;int n;
                    while((n=in.read(buf))!=-1){total+=n;if(total>10*1024*1024)throw new IOException("Too large");out.write(buf,0,n);}
                }
                return module("m2_bridge").callAttr("import_local_text",tmp.getAbsolutePath()).toString();
            }finally{tmp.delete();}
        },value->{importedText=value;show("Import");});
    }
    private void readImage(android.net.Uri uri){
        task("Reading image with your provider…",()->{
            String mime=getContentResolver().getType(uri);
            String suffix="image/png".equals(mime)?".png":"image/jpeg".equals(mime)?".jpg":"image/webp".equals(mime)?".webp":"";
            if(suffix.isEmpty())throw new IOException("Use PNG, JPEG or WebP");
            File tmp=File.createTempFile("ocr-",suffix,getCacheDir());
            try{
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){
                    if(in==null)throw new IOException("Cannot read image");
                    byte[] buf=new byte[8192];long total=0;int n;
                    while((n=in.read(buf))!=-1){total+=n;if(total>4*1024*1024)throw new IOException("Image exceeds 4 MiB");out.write(buf,0,n);}
                }
                return providerCall((cfg,key)->module("m2_bridge.import_runtime").callAttr("transcribe_image",cfg,key,tmp.getAbsolutePath()).toString());
            }finally{tmp.delete();}
        },value->{importedText=value;show("Import");});
    }
    @Override protected void onPause(){releaseAudio();super.onPause();}
    @Override protected void onDestroy(){releaseAudio();worker.shutdownNow();super.onDestroy();}

}
