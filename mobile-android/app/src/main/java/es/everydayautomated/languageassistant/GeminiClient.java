package es.everydayautomated.languageassistant;

import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class GeminiClient {
    static final String DEFAULT_TEXT_MODEL = "gemini-3.8-flash";
    static final String DEFAULT_TTS_MODEL = "gemini-3.8-flash-tts";
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/";
    private final String key, textModel, ttsModel;
    GeminiClient(String key, String textModel, String ttsModel) {
        if (key == null || key.trim().isEmpty()) throw new IllegalArgumentException("Save your Gemini API key in Settings first.");
        if (!textModel.matches("[a-zA-Z0-9._-]+") || !ttsModel.matches("[a-zA-Z0-9._-]+")) throw new IllegalArgumentException("Invalid model name.");
        this.key = key; this.textModel = textModel; this.ttsModel = ttsModel;
    }
    static JSONObject obj(Object... args) throws JSONException {
        JSONObject o = new JSONObject(); for (int i=0; i<args.length; i+=2) o.put((String)args[i], args[i+1]); return o;
    }
    static JSONArray arr(Object... args) { JSONArray a = new JSONArray(); for (Object x: args) a.put(x); return a; }
    static byte[] read(InputStream input, int limit) throws IOException {
        try (InputStream in=input; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192]; int n;
            while ((n=in.read(buf))!=-1) { if (out.size()+n>limit) throw new IOException("File or response exceeds size limit."); out.write(buf,0,n); }
            return out.toByteArray();
        }
    }
    private JSONObject post(String path, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection)new URL(BASE+path).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("POST"); conn.setConnectTimeout(20000); conn.setReadTimeout(120000);
            conn.setRequestProperty("x-goog-api-key", key); conn.setRequestProperty("Content-Type","application/json");
            conn.setDoOutput(true);
            byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out=conn.getOutputStream()) { out.write(payload); }
            int status=conn.getResponseCode();
            if (status<200 || status>=300) throw new IOException("Gemini HTTP "+status+". Check the key, model, quota and billing.");
            return new JSONObject(new String(read(conn.getInputStream(), 24*1024*1024), StandardCharsets.UTF_8));
        } finally { conn.disconnect(); }
    }
    String generate(String prompt, byte[] media, String mime, boolean json) throws Exception {
        JSONArray parts=arr(obj("text",prompt));
        if (media!=null) parts.put(obj("inlineData",obj("mimeType",mime,"data",Base64.encodeToString(media,Base64.NO_WRAP))));
        JSONObject body=obj("contents",arr(obj("role","user","parts",parts)),
            "generationConfig",obj("responseMimeType",json?"application/json":"text/plain","maxOutputTokens",4096));
        JSONObject response=post("models/"+textModel+":generateContent",body);
        JSONArray candidates=response.optJSONArray("candidates");
        if(candidates==null || candidates.length()==0) throw new IOException("Gemini returned no candidate.");
        JSONObject candidate=candidates.getJSONObject(0);
        if(!"STOP".equals(candidate.optString("finishReason","STOP"))) throw new IOException("Incomplete or blocked Gemini response.");
        JSONArray out=candidate.getJSONObject("content").getJSONArray("parts");
        StringBuilder text=new StringBuilder();
        for(int i=0;i<out.length();i++){ JSONObject p=out.getJSONObject(i); if(!p.optBoolean("thought")) text.append(p.optString("text")); }
        if(text.toString().trim().isEmpty()) throw new IOException("Empty Gemini response.");
        return text.toString().trim();
    }
    String text(String prompt) throws Exception {return generate(prompt,null,null,false);}
    JSONObject json(String prompt) throws Exception {return new JSONObject(generate(prompt,null,null,true));}
    byte[] speech(String transcript) throws Exception {
        JSONObject response=post("interactions",obj("model",ttsModel,"store",false,
          "input",arr(obj("type","user_input","content",arr(obj("type","text","text",transcript)))),
          "response_format",obj("type","audio"),"generation_config",obj("speech_config",arr(obj("voice","Kore")))));
        JSONArray steps=response.getJSONArray("steps"); String data="";
        for(int i=0;i<steps.length();i++){
            JSONObject step=steps.getJSONObject(i); if(!"model_output".equals(step.optString("type")))continue;
            JSONArray content=step.optJSONArray("content"); if(content==null)continue;
            for(int j=0;j<content.length();j++){JSONObject part=content.getJSONObject(j);if("audio".equals(part.optString("type")))data=part.optString("data");}
        }
        if(data.isEmpty())throw new IOException("No generated audio.");
        byte[] wav=Base64.decode(data,Base64.DEFAULT);
        if(wav.length<44 || wav[0]!='R' || wav[1]!='I' || wav[2]!='F' || wav[3]!='F') throw new IOException("Unexpected TTS audio format (expected WAV).");
        return wav;
    }
}
