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
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Intent intent=new Intent(inst.getTargetContext(),LearningActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        LearningActivity activity=(LearningActivity)inst.startActivitySync(intent);
        try {
            inst.runOnMainSync(()->{
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("home_create"));
                Button review=activity.getWindow().getDecorView().findViewWithTag("nav_Review");
                assertNotNull(review);
                review.performClick();
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("raw_card"));
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("validate_card"));
                activity.getWindow().getDecorView().findViewWithTag("nav_Practice").performClick();
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("practice_mode"));
                activity.getWindow().getDecorView().findViewWithTag("nav_Import").performClick();
                assertNotNull(activity.getWindow().getDecorView().findViewWithTag("pick_image"));
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
}
