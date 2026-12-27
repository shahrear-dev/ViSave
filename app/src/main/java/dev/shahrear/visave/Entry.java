package dev.shahrear.visave;

import java.util.*;

public final class Entry implements Cloneable {
    static final String WAIT="Queued", ACTIVE="Active", DONE="Completed", FAIL="Failed", CANCEL="Cancelled";
    public String id=UUID.randomUUID().toString(), url="", site="Direct", title="", thumbnail="", tree="";
    public String source="", name="", mime="video/*", uri="", work="", status=WAIT, error="";
    public int priority=1, choice=0;
    public boolean immediate, removed, audioOnly;
    public long dm=-1, created, finished, duration=-1, size=-1;
    public ArrayList<Choice> choices=new ArrayList<>();
    public transient long bytes=-1,total=-1,speed=-1,eta=-1,lastTime;
    public transient int percent=-1;
    public transient boolean available, estimated, waiting, encoding;

    public static final class Choice {
        public String label="", selector="";
        public long size=-1;
        public Choice() {}
        Choice(String label,String selector,long size) {
            this.label=label; this.selector=selector; this.size=size;
        }
    }
    Choice selected(){ return choices.get(choice); }
    boolean state(String value){ return status.equals(value); }
    boolean same(Entry b){
        return url.equals(b.url) && tree.equals(b.tree) && !choices.isEmpty() && !b.choices.isEmpty()
                && audioOnly==b.audioOnly && (audioOnly || selected().selector.equals(b.selected().selector));
    }
    String kind(){return audioOnly?site+" · MP3":site;}
    Entry copy(){
        try { return (Entry)clone(); } catch(CloneNotSupportedException e){ throw new AssertionError(e); }
    }
    static int reason(String key){
        switch(key){
            case "mp3": return R.string.mp3_error;
            case "disk": return R.string.disk_full;
            case "direct": return R.string.failure;
            case "storage": return R.string.social_storage;
            case "network": return R.string.offline;
            case "ip": return R.string.social_ip;
            case "verification": return R.string.social_verify;
            case "login": return R.string.social_login;
            case "limit": return R.string.social_limit;
            case "format": return R.string.social_format;
            case "audio": return R.string.missing_audio;
            case "join": return R.string.join_failed;
            case "decode": return R.string.social_decode;
            case "blocked": return R.string.social_blocked;
            case "engine": return R.string.social_engine;
            case "missing": return R.string.transfer_lost;
            default: return R.string.social_failed;
        }
    }
}
