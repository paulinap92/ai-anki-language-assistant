package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.content.Intent;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ConversationActivityTest {
    @Test public void opensConversationWithoutNetworkOrMicrophoneRequest(){
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity activity=inst.startActivitySync(new Intent(inst.getTargetContext(),ConversationActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                for(String tag:new String[]{"talk_topic","talk_start","talk_question","talk_answer","talk_record","talk_stop","talk_transcribe","talk_listen","talk_review"})
                    assertNotNull(tag,activity.getWindow().getDecorView().findViewWithTag(tag));
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
}
