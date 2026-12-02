package es.everydayautomated.languageassistant.m1;

import android.app.Instrumentation;
import android.content.Intent;
import android.widget.Button;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LearningActivityTest {
    @Test public void opensNativeWorkspaceAndOfflineReview() {
        if (!BuildConfig.ENGINE_MODE.equals("m4")) return;
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Intent intent=new Intent(inst.getTargetContext(),LearningActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        LearningActivity activity=(LearningActivity)inst.startActivitySync(intent);
        try {
            inst.runOnMainSync(()->{
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("home_profile"));
                Button review=activity.getWindow().getDecorView().findViewWithTag("nav_Review");
                assertNotNull(review);
                review.performClick();
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("raw_card"));
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("validate_card"));
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
}
