package es.everydayautomated.languageassistant.m1;
import android.content.ContentValues;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class AnkiExportTest {
    @Test public void contentValuesPreserveOrderAndEmptyFields()throws Exception{
        JSONObject row=new JSONObject().put("model_id",123L).put("fields",new JSONArray().put("aunar").put("").put("unir"));
        ContentValues v=AnkiWriter.valuesFor(row);
        assertEquals(Long.valueOf(123L),v.getAsLong("mid"));
        assertEquals("aunar"+(char)31+(char)31+"unir",v.getAsString("flds"));
    }
}
