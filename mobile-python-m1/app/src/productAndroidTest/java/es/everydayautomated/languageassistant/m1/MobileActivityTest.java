package es.everydayautomated.languageassistant.m1;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class MobileActivityTest {
    private View find(View view, String tag) {
        if(tag.equals(view.getTag())) return view;
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) {
                View result=find(group.getChildAt(i),tag);
                if(result!=null) return result;
            }
        }
        return null;
    }
    @Test public void opensRealSettingsAndCreateScreenWithoutApiCalls() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Intent intent=new Intent(inst.getTargetContext(),MobileActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity=inst.startActivitySync(intent);
        try {
            inst.runOnMainSync(() -> {
                View root=activity.getWindow().getDecorView();
                assertNotNull(find(root,"provider"));
                assertTrue(find(root,"api_key") instanceof EditText);
                assertEquals("",((EditText)find(root,"api_key")).getText().toString());
                assertNotNull(find(root,"save_settings"));
                find(root,"nav_Create").performClick();
                assertNotNull(find(root,"generation_input"));
                assertNotNull(find(root,"generate"));
                assertNotNull(find(root,"save_draft"));
                assertNotNull(find(root,"approve_generated"));
                assertNotNull(find(root,"nav_Study"));
                find(root,"nav_Settings").performClick();
                assertNotNull(find(root,"api_key"));
            });
        } finally { inst.runOnMainSync(activity::finish); }
    }
}
