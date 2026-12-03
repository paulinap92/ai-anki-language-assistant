package es.everydayautomated.languageassistant.m1;
import android.app.Activity;
import android.content.Intent;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AnkiActivityTest {
    @Test public void opensWithoutRequestingPermissionOrWriting(){
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity activity=inst.startActivitySync(new Intent(inst.getTargetContext(),AnkiActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("anki_connect"));
                assertFalse(activity.getWindow().getDecorView().findViewWithTag("anki_practice").isEnabled());
                assertFalse(activity.getWindow().getDecorView().findViewWithTag("anki_talk").isEnabled());
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
    @Test public void quoteDeckSearch(){assertEquals("\"deck:Spanish::C1\"",AnkiReader.deckSearch("Spanish::C1"));}
}
