package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

public class ProbeActivity extends Activity {
    private static synchronized void startPython(android.content.Context context) {
        if (!Python.isStarted()) Python.start(new AndroidPlatform(context.getApplicationContext()));
    }
    static synchronized String probe(android.content.Context context) {
        startPython(context);
        return Python.getInstance().getModule("m1_probe").callAttr("run", BuildConfig.ENGINE_MODE).toString();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView result = new TextView(this);
        result.setPadding(24, 24, 24, 24);
        result.setText("Running original Python regression tests offline…");
        ScrollView scroll = new ScrollView(this);
        scroll.addView(result);
        setContentView(scroll);
        new Thread(() -> {
            String output;
            try { output = probe(this); }
            catch (Exception ex) { output = "M1 BLOCKED: " + ex; }
            final String message = output;
            runOnUiThread(() -> result.setText(message));
        }).start();
    }
}
