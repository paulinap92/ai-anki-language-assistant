package es.everydayautomated.languageassistant.m1;

import android.media.AudioRecord;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded foreground-only mono PCM capture. No network or provider dependency. */
final class WavRecorder {
    private static final int RATE=16000, MAX_BYTES=RATE*2*30;
    private final AtomicBoolean stopped=new AtomicBoolean(false);
    void stop(){stopped.set(true);}
    File capture(File file) throws IOException {
        int minimum=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(minimum<=0)throw new IOException("Microphone unavailable");
        AudioRecord record=new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(minimum,4096));
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try {
            if(record.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Microphone unavailable");
            if(stopped.get())throw new IOException("Recording cancelled");
            record.startRecording();
            byte[] buffer=new byte[4096];
            while(!stopped.get() && data.size()<MAX_BYTES) {
                int n=record.read(buffer,0,Math.min(buffer.length,MAX_BYTES-data.size()));
                if(n<0)throw new IOException("Recording failed");
                if(n>0)data.write(buffer,0,n);
            }
        }finally{
            try{if(record.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)record.stop();}finally{record.release();}
        }
        byte[] pcm=data.toByteArray();
        int length=pcm.length & ~1;
        if(length==0)throw new IOException("Empty recording");
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(file))){
            out.writeBytes("RIFF");le32(out,36+length);out.writeBytes("WAVEfmt ");le32(out,16);
            le16(out,1);le16(out,1);le32(out,RATE);le32(out,RATE*2);
            le16(out,2);le16(out,16);out.writeBytes("data");le32(out,length);out.write(pcm,0,length);
        }
        return file;
    }
    private static void le32(DataOutputStream out,int v)throws IOException{out.writeInt(Integer.reverseBytes(v));}
    private static void le16(DataOutputStream out,int v)throws IOException{out.writeShort(Short.reverseBytes((short)v));}
}
