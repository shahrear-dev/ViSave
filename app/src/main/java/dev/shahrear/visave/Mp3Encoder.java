package dev.shahrear.visave;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;

/** Decodes the first audio stream in bounded buffers. Only the finished MP3 is published. */
final class Mp3Encoder {
    interface Progress {
        void update(int percent) throws InterruptedIOException;
    }
    static final class MissingAudio extends IOException {}
    private static native long openEncoder(int sampleRate,int channels);
    private static native int encode(long handle,short[] pcm,int count,byte[] result);
    private static native void closeEncoder(long handle);

    private static int get(MediaFormat f,String key,int fallback){
        return f.containsKey(key)?f.getInteger(key):fallback;
    }
    private static void write(OutputStream to,byte[] bytes,int n) throws IOException {
        if(n<0 || n>bytes.length)throw new IOException("MP3 encoding failed");
        to.write(bytes,0,n);
    }

    static void convert(File source,File target,Progress progress) throws Exception {
        System.loadLibrary("visavemp3");
        MediaExtractor ex=new MediaExtractor();
        MediaCodec decoder=null;
        long handle=0;
        try(BufferedOutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
            ex.setDataSource(source.getAbsolutePath());
            MediaFormat input=null;
            for(int i=0;i<ex.getTrackCount();i++){
                MediaFormat f=ex.getTrackFormat(i);
                if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){
                    input=f;ex.selectTrack(i);break;
                }
            }
            if(input==null)throw new MissingAudio();
            long duration=input.containsKey(MediaFormat.KEY_DURATION)?input.getLong(MediaFormat.KEY_DURATION):-1;
            decoder=MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME));
            decoder.configure(input,null,null,0);
            decoder.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            short[] pcm=new short[8192];
            byte[] bytes=new byte[18432];
            boolean end=false;
            int encoding=0,channels=0,rate=0;
            long last=SystemClock.elapsedRealtime(),firstPts=-1;
            int percent=-1;
            while(true){
                progress.update(percent);
                if(!end){
                    int idx=decoder.dequeueInputBuffer(10000);
                    if(idx>=0){
                        int n=ex.readSampleData(decoder.getInputBuffer(idx),0);
                        if(n<0){
                            decoder.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            end=true;
                        }else{
                            decoder.queueInputBuffer(idx,0,n,ex.getSampleTime(),0);
                            ex.advance();
                        }
                    }
                }
                int idx=decoder.dequeueOutputBuffer(info,10000);
                if(idx<0){
                    if(SystemClock.elapsedRealtime()-last>30000)throw new IOException("Decoder stalled");
                    continue;
                }
                last=SystemClock.elapsedRealtime();
                try{
                    if(info.size>0 && (info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        MediaFormat fmt=decoder.getOutputFormat(idx);
                        int ch=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        int hz=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        int type=get(fmt,MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
                        if(handle==0){
                            if(ch<1 || ch>2 || (type!=AudioFormat.ENCODING_PCM_16BIT && type!=AudioFormat.ENCODING_PCM_FLOAT))
                                throw new IOException("Unsupported PCM format");
                            channels=ch;rate=hz;encoding=type;
                            handle=openEncoder(rate,channels);
                            if(handle==0)throw new IOException("MP3 encoder unavailable");
                            firstPts=info.presentationTimeUs;
                        }
                        if(ch!=channels || hz!=rate || type!=encoding)throw new IOException("Audio format changed");
                        ByteBuffer data=decoder.getOutputBuffer(idx).order(ByteOrder.nativeOrder());
                        data.position(info.offset);data.limit(info.offset+info.size);
                        int width=encoding==AudioFormat.ENCODING_PCM_FLOAT?4:2;
                        if(data.remaining()%(width*channels)!=0)throw new IOException("Incomplete PCM frame");
                        while(data.hasRemaining()){
                            int samples=Math.min(pcm.length,data.remaining()/width);
                            if(width==2){
                                data.asShortBuffer().get(pcm,0,samples);
                                data.position(data.position()+samples*2);
                            }else{
                                for(int i=0;i<samples;i++)pcm[i]=(short)Math.max(-32768,Math.min(32767,Math.round(32768*data.getFloat())));
                            }
                            write(out,bytes,encode(handle,pcm,samples,bytes));
                        }
                        if(duration>0)percent=(int)Math.max(0,Math.min(99,(info.presentationTimeUs-firstPts)*100/duration));
                    }
                }finally{decoder.releaseOutputBuffer(idx,false);}
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
            }
            if(handle==0)throw new MissingAudio();
            write(out,bytes,encode(handle,pcm,0,bytes));
        }finally{
            if(handle!=0)closeEncoder(handle);
            if(decoder!=null)decoder.release();
            ex.release();
        }
        MediaExtractor check=new MediaExtractor();
        try{
            check.setDataSource(target.getAbsolutePath());
            if(check.getTrackCount()!=1 || !"audio/mpeg".equals(check.getTrackFormat(0).getString(MediaFormat.KEY_MIME)))
                throw new IOException("Invalid MP3 output");
            check.selectTrack(0);
            if(check.getSampleTime()<0)throw new IOException("Empty MP3 output");
        }finally{check.release();}
    }
}
