package es.everydayautomated.languageassistant.m1;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class EngineTest {
    @Test public void originalPythonRegressionSuite() throws Exception {
        String raw = ProbeActivity.probe(InstrumentationRegistry.getInstrumentation().getTargetContext());
        android.util.Log.i("M1PythonProbe", raw);
        JSONObject report = new JSONObject(raw);
        assertEquals(BuildConfig.ENGINE_MODE, report.getString("mode"));
        assertTrue(raw, report.getInt("verified_original_files") > 0);
        assertTrue(raw, report.getBoolean("ok"));
    }
}
