package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.chaquo.python.Python;
import com.chaquo.python.PyObject;
import com.chaquo.python.android.AndroidPlatform;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Product alpha; UI only, generation and draft validation live in Python. */
public class MobileActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout root, nav, body;
    private TextView status;
    private ProviderSecretStore secrets;
    private SharedPreferences prefs;
    private boolean busy;
    private String pendingDraft;
    private String importedSource = "";
    private String importedKind = "";
    private static final int STUDY_REQUEST = 411;
    private static final String[] MODEL_KEYS = {"text_model", "vision_model", "stt_model", "tts_model", "voice"};
    private static final String[] MODEL_LABELS = {"Text model", "Vision model", "Speech recognition model", "Speech synthesis model", "Voice"};
    private static final String[] GEMINI_DEFAULTS = {"gemini-2.5-flash", "gemini-2.5-flash", "gemini-2.5-flash", "gemini-3.1-flash-tts-preview", "Kore"};
    private static final String[] OPENAI_DEFAULTS = {"gpt-4.1-mini", "gpt-4.1-mini", "gpt-4o-mini-transcribe", "gpt-4o-mini-tts", "coral"};

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        secrets = new ProviderSecretStore(this);
        prefs = getSharedPreferences("mobile_settings", MODE_PRIVATE);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.setBackgroundColor(Color.rgb(248,250,252));
        TextView heading = text("Language Assistant", 26);
        heading.setTextColor(Color.rgb(18,45,68)); root.addView(heading);
        nav = new LinearLayout(this); nav.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView navScroll = new HorizontalScrollView(this);
        navScroll.addView(nav); root.addView(navScroll);
        for (String page : new String[]{"Create", "Batch", "Drafts", "Study", "Talk", "Anki", "Settings"}) {
            Button button = new Button(this); button.setText(page);
            button.setTag("nav_"+page);
            button.setAllCaps(false);
            nav.addView(button, new LinearLayout.LayoutParams(-2, -2));
            button.setOnClickListener(v -> {
                if (busy) return;
                if ("Settings".equals(page)) settings();
                else if ("Drafts".equals(page)) drafts();
                else if ("Anki".equals(page)) startActivity(new android.content.Intent(this, AnkiActivity.class));
                else if ("Batch".equals(page)) startActivity(new android.content.Intent(this, BatchActivity.class));
                else if ("Talk".equals(page)) startActivityForResult(new android.content.Intent(this, ConversationActivity.class), STUDY_REQUEST);
                else if ("Study".equals(page)) startActivityForResult(new android.content.Intent(this, LearningActivity.class), STUDY_REQUEST);
                else create();
            });
        }
        status = text("", 14); status.setTag("status"); root.addView(status);
        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        settings();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size);
        t.setTextColor(Color.rgb(30,41,59)); t.setPadding(0,dp(6),0,dp(6)); return t;
    }
    private void label(String value) { body.addView(text(value, 16)); }
    private EditText field(String label, String value, boolean multiline, String tag) {
        label(label); EditText e = new EditText(this);
        e.setText(value); e.setTag(tag); e.setTextSize(16); e.setSaveEnabled(false);
        if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
        } else { e.setSingleLine(true); }
        body.addView(e, new LinearLayout.LayoutParams(-1,-2)); return e;
    }
    private Button button(String name, String tag, Runnable run) {
        Button b = new Button(this); b.setText(name); b.setTag(tag); body.addView(b);
        b.setOnClickListener(v -> { if (!busy) run.run(); }); return b;
    }
    private Spinner selector(String[] choices, String tag) {
        Spinner s = new Spinner(this); s.setTag(tag);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, choices);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a); body.addView(s); return s;
    }
    private void screen(boolean privateScreen) {
        pendingDraft = null; body.removeAllViews(); status.setText("");
        if (privateScreen) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    private static synchronized PyObject module(android.content.Context ctx, String name) {
        if (!Python.isStarted()) Python.start(new AndroidPlatform(ctx.getApplicationContext()));
        return Python.getInstance().getModule(name);
    }
    private String directory() { return getFilesDir().getAbsolutePath(); }
    private interface Task { String execute() throws Exception; }
    private interface Result { void accept(String value) throws Exception; }
    private void run(String message, Task task, Result success) {
        if (busy) return;
        busy = true; status.setText(message);
        worker.submit(() -> {
            String result = null; boolean ok = false;
            String errorCode = "ANDROID_OR_BRIDGE";
            try { result = task.execute(); ok = true; }
            catch (com.chaquo.python.PyException ex) { errorCode="PYTHON_BRIDGE"; }
            catch (SecurityException ex) { errorCode="LOCAL_SECURITY"; }
            catch (Exception ignored) {}
            final String safeErrorCode=errorCode;
            final String output = result; final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                if (!done) { status.setText("Operation failed ["+safeErrorCode+"]. Please report this code."); return; }
                try { status.setText(""); success.accept(output); }
                catch (Exception ignored) { status.setText("Could not display result."); }
            });
        });
    }

    private void settings() {
        screen(true);
        label("One provider · one API key");
        label("The key is encrypted on this device. No account or app server. Generation sends the selected input to the chosen provider and may incur API charges.");
        Spinner provider = selector(new String[]{"Gemini","OpenAI"}, "provider");
        String active = prefs.getString("provider", "Gemini");
        provider.setSelection("OpenAI".equals(active) ? 1 : 0);
        EditText key = field("API key (leave empty to keep the current key)", "", false, "api_key");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setSaveEnabled(false);
        EditText language = field("Learning language", prefs.getString("language", "Spanish"), false, "language");
        EditText level = field("Level", prefs.getString("level", "C1"), false, "level");
        EditText support = field("Explanation language", prefs.getString("support", "Polish"), false, "support");
        label("Model IDs — editable suggestions from desktop settings; live availability not verified.");
        EditText[] models = new EditText[MODEL_KEYS.length];
        for (int i=0;i<models.length;i++) models[i]=field(MODEL_LABELS[i],"",false,MODEL_KEYS[i]);
        Runnable updateModels = () -> {
            String selected = provider.getSelectedItem().toString();
            String[] defaults = "OpenAI".equals(selected) ? OPENAI_DEFAULTS : GEMINI_DEFAULTS;
            for (int i=0;i<models.length;i++) models[i].setText(prefs.getString(selected+"_"+MODEL_KEYS[i], defaults[i]));
        };
        updateModels.run();
        provider.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { updateModels.run(); key.setText(""); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        button("Save settings", "save_settings", () -> {
            String selected = provider.getSelectedItem().toString();
            String typed = key.getText().toString().trim();
            String lang = language.getText().toString().trim(), lvl = level.getText().toString().trim(), sup = support.getText().toString().trim();
            String[] chosen = new String[models.length];
            for (int i=0;i<models.length;i++) chosen[i]=models[i].getText().toString().trim();
            if (lang.isEmpty() || lvl.isEmpty() || sup.isEmpty()) { status.setText("Complete the language profile."); return; }
            for (String m : chosen) if (m.isEmpty()) { status.setText("Complete all model settings."); return; }
            key.setText("");
            run("Saving locally…", () -> {
                ProviderSecretStore.Credential current = secrets.load();
                if (typed.isEmpty() && (current == null || !selected.equals(current.provider))) {
                    return "missing";
                }
                JSONObject profile = new JSONObject();
                profile.put("learning_language",lang); profile.put("level",lvl); profile.put("support_language",sup);
                module(this,"m2_bridge").callAttr("save_profile",profile.toString(),directory());
                if (!typed.isEmpty()) secrets.save(selected,typed);
                SharedPreferences.Editor edit = prefs.edit().putString("provider",selected)
                        .putString("language",lang).putString("level",lvl).putString("support",sup);
                for (int i=0;i<chosen.length;i++) edit.putString(selected+"_"+MODEL_KEYS[i],chosen[i]);
                if (!edit.commit()) throw new IllegalStateException();
                return "saved";
            }, result -> {
                if ("missing".equals(result)) { status.setText("Enter the API key for the selected provider."); }
                else { status.setText("Settings saved locally."); }
            });
        });
        button("Test saved AI connection (API)", "test_provider", () -> {
            run("Testing saved provider…", () -> {
                ProviderSecretStore.Credential credential=secrets.load();
                if(credential==null||!credential.provider.equals(prefs.getString("provider","Gemini")))return "";
                return module(this,"m2_bridge.diagnostics").callAttr("test_connection",providerConfig(credential.provider).toString(),credential.apiKey).toString();
            }, result -> {
                if(result.isEmpty()){status.setText("Save settings and API key first.");return;}
                JSONObject report=new JSONObject(result);
                status.setText(report.getBoolean("ok")?"AI connection OK (text model).":diagnosticMessage(report));
            });
        });
        button("Remove stored API key", "remove_key", () ->
            run("Removing…", () -> { secrets.clear(); return ""; }, v -> status.setText("Key removed.")));
    }

    private static String diagnosticMessage(JSONObject report) {
        String code=report.optString("code","ENGINE_ERROR"), stage=report.optString("stage","unknown");
        String detail;
        switch(code){
            case "AUTH_OR_ACCESS": detail="API key or model access rejected.";break;
            case "MODEL_NOT_FOUND": detail="Text model unavailable for this API key.";break;
            case "QUOTA_OR_RATE_LIMIT": detail="Check provider credits, quota or rate limit.";break;
            case "REQUEST_REJECTED": detail="Provider rejected request; check key and model configuration.";break;
            case "NETWORK_OR_TLS": detail="Network or certificate connection problem.";break;
            case "NETWORK_TIMEOUT": detail="Provider did not respond in time.";break;
            case "PROVIDER_UNAVAILABLE": detail="Provider service error.";break;
            case "PYTHON_DEPENDENCY": detail="Missing Python dependency.";break;
            case "INVALID_DATA": detail="Input, configuration or generated card failed validation.";break;
            case "EMPTY_RESPONSE": detail="Provider returned no text.";break;
            default: detail="Unexpected engine error.";
        }
        return detail+" ["+stage+"/"+code+"]";
    }
    private JSONObject providerConfig(String provider) throws Exception {
        JSONObject config = new JSONObject(); config.put("provider",provider);
        String[] defaults = "OpenAI".equals(provider) ? OPENAI_DEFAULTS : GEMINI_DEFAULTS;
        for (int i=0;i<MODEL_KEYS.length;i++) config.put(MODEL_KEYS[i],prefs.getString(provider+"_"+MODEL_KEYS[i],defaults[i]));
        return config;
    }

    private void create() {
        screen(false);
        label("Create a flashcard");
        label("Choose a workflow. AI output is a draft requiring review.");
        Spinner mode = selector(new String[]{"Vocabulary","Provided example","Grammar"},"generation_mode");
        if("grammar".equals(importedKind))mode.setSelection(2);
        importedKind="";
        EditText input = field("Word, expression or grammar target / target | sentence", importedSource, true, "generation_input");
        importedSource = "";
        EditText topic = field("Optional topic / context", "", false, "topic");
        TextView preview = text("No result yet.",16); preview.setTag("preview");
        Button generate = button("Generate (API)", "generate", () -> {
            String value = input.getText().toString().trim(), context = topic.getText().toString().trim();
            if (value.isEmpty() || value.length()>4000 || context.length()>1000) { status.setText("Enter a valid item (up to 4000 characters)."); return; }
            pendingDraft = null;
            String kind = new String[]{"vocabulary","provided_example","grammar"}[mode.getSelectedItemPosition()];
            run("Generating with your selected provider…", () -> {
                ProviderSecretStore.Credential credential=secrets.load();
                if (credential==null || !credential.provider.equals(prefs.getString("provider","Gemini"))) return "";
                return module(this,"m2_bridge.diagnostics").callAttr("checked_generate",
                    providerConfig(credential.provider).toString(), credential.apiKey, kind, value,
                    prefs.getString("language","Spanish"), prefs.getString("support","Polish"), context).toString();
            }, output -> {
                if (output.isEmpty()) { status.setText("Save an API key in Settings first."); return; }
                JSONObject report = new JSONObject(output);
                if(!report.getBoolean("ok")){status.setText(diagnosticMessage(report));return;}
                JSONObject draft=report.getJSONObject("draft");
                pendingDraft = draft.toString();
                preview.setText(draft.getString("preview"));
                status.setText("Review the generated content before saving.");
            });
        });
        body.addView(preview);
        button("Approve into local collection", "approve_generated", () -> {
            if (pendingDraft==null) { status.setText("Generate and review a card first."); return; }
            String raw=pendingDraft;
            confirmApproval(() -> module(this,"m2_bridge.mobile_runtime").callAttr("approve_generated",directory(),raw).toString(),
                value -> { pendingDraft=null; status.setText("Approved locally. Open Study → Cards or Practice."); });
        });
        button("Save as local draft", "save_draft", () -> {
            if (pendingDraft==null) { status.setText("Generate a draft first."); return; }
            String raw = pendingDraft;
            run("Saving draft…", () -> module(this,"m2_bridge.mobile_runtime").callAttr("save_draft",directory(),raw).toString(),
                result -> { pendingDraft=null; status.setText("Draft saved locally. Not exported to Anki."); });
        });
    }

    private void drafts() {
        screen(false); label("Local drafts");
        TextView results = text("Loading…",16); results.setTag("draft_list"); body.addView(results);
        run("Reading local drafts…", () -> module(this,"m2_bridge.mobile_runtime").callAttr("list_drafts",directory()).toString(),
            output -> {
                JSONArray list = new JSONArray(output); StringBuilder sb = new StringBuilder();
                for(int i=0;i<list.length();i++) {
                    JSONObject entry=list.getJSONObject(i);
                    String id=entry.getString("id");
                    body.addView(text("DRAFT "+(i+1)+" · "+entry.getString("kind")+"\n\n"+entry.getString("preview"),16));
                    button("Approve draft "+(i+1),"approve_draft_"+id,()->confirmApproval(
                        ()->module(this,"m2_bridge.mobile_runtime").callAttr("approve_saved_draft",directory(),id).toString(),
                        value->status.setText("Approved locally. Draft retained for review.")));
                }
                results.setText(list.length()==0 ? "No local drafts yet." : list.length()+" saved drafts");
            });
    }
    private void confirmApproval(Task action, Result success) {
        new android.app.AlertDialog.Builder(this).setTitle("Approve this card?")
            .setMessage("Save to your local practice collection, not AnkiDroid.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Approve",(d,w)->run("Approving locally…",action,success)).show();
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data) {
        super.onActivityResult(request,result,data);
        if(request==STUDY_REQUEST && result==RESULT_OK && data!=null) {
            String value=data.getStringExtra("imported_text");
            if(value!=null && value.length()<=4000) { importedSource=value; importedKind=data.getStringExtra("generation_kind"); create(); }
        }
    }
    @Override protected void onDestroy() { worker.shutdown(); super.onDestroy(); }
}
