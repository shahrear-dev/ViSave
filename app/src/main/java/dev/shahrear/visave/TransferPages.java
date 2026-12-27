package dev.shahrear.visave;

import android.app.Dialog;
import android.content.ClipData;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static dev.shahrear.visave.Entry.*;

final class TransferPages {
    final DashboardActivity a;
    final Ui u;
    final LinearLayout p;
    final Downloads m;
    final Ledger ledger;
    static final String[] PRIORITY={"High","Normal","Low"};
    TransferPages(DashboardActivity a){
        this.a=a;u=a.u;p=a.pages;m=a.model;ledger=m.ledger;
    }
    void downloads(){
        Ledger.Snapshot s=a.data;
        LinearLayout row=u.full(p,u.box(true),0);
        u.flex(row,u.text(s.active+" active   ·   "+s.queue.size()+" queued",14,u.soft,false),0);
        if(s.active+s.queue.size()>0){
            u.action(row,s.paused?"Resume All":"Pause All",()->pause(!s.paused));
            u.note(p,"Pause holds new starts. Active transfers can finish or be cancelled.",0);
        }
        LinearLayout tabs=u.full(p,u.box(true),12);
        String[] states={ACTIVE,DONE,FAIL};
        for(int i=0;i<3;i++){
            final int idx=i;
            TextView b=u.flex(tabs,u.button(states[i],false,()->{m.tab=idx;a.refresh();a.scroll.scrollTo(0,0);}),i==0?0:5);
            b.setPadding(0,u.dp(5),0,u.dp(5));
            u.chosen(b,m.tab==i);
        }
        int count=0;
        for(Entry e:s.attempts)if(e.state(states[m.tab])){card(e);count++;}
        if(count==0)u.empty(p,R.drawable.ic_save,new String[]{"Nothing downloading","No completed downloads","No failed downloads"}[m.tab],
                m.tab==0 && !s.queue.isEmpty()?"Your pending files are in Queue.":"Your "+states[m.tab].toLowerCase(Locale.ROOT)+" transfers will appear here.",
                s.queue.isEmpty()?"Add a link":"View queue",()->a.show(s.queue.isEmpty()?0:2));
    }
    private void card(Entry e){
        LinearLayout b=(LinearLayout)a.getLayoutInflater().inflate(R.layout.transfer,p,false);
        p.addView(b);
        TextView title=b.findViewById(R.id.filename),status=b.findViewById(R.id.status),action=b.findViewById(R.id.action);
        title.setText(e.title+(e.audioOnly?"  ·  MP3":""));title.setTextSize(16);title.setMaxLines(Integer.MAX_VALUE);
        ProgressBar bar=b.findViewById(R.id.progress);
        if(e.state(ACTIVE)){
            bar.setIndeterminate(e.percent<0 || e.percent>100);
            if(!bar.isIndeterminate())bar.setProgress(e.percent);
            StringBuilder line=new StringBuilder(e.kind());
            if(e.percent==101)line.append("  ·  Saving file…");
            else if(e.percent==102)line.append("  ·  Combining audio and video…");
            else if(e.encoding){
                line.append("  ·  Converting");
                if(e.percent>=0)line.append("  ·  ").append(e.percent).append("%");
            }
            else if(e.waiting)line.append("  ·  Waiting for network or retry");
            else {
                if(e.percent>=0)line.append("  ·  ").append(e.estimated?"~":"").append(e.percent).append("%");
                if(e.bytes>=0)line.append("  ·  ").append(u.size(e.bytes));
                if(e.total>0)line.append(" / ").append(e.estimated?"~":"").append(u.size(e.total));
                if(e.speed>0)line.append("\n").append(u.size(e.speed)).append("/s");
                if(e.eta>0)line.append("  ·  ~").append(u.time(e.eta*1000)).append(" left");
                if(e.bytes<0 && e.percent<0)line.append("  ·  Preparing…");
            }
            status.setText(line);
            action.setText(R.string.cancel_download);action.setOnClickListener(v->ledger.cancel(e.id));
            action.setEnabled(e.percent<101);
        }else{
            bar.setVisibility(View.GONE);
            if(e.state(DONE)){
                status.setText(e.kind()+"  ·  "+u.size(e.size)+(e.available?"  ·  "+u.time(e.duration):"  ·  File unavailable"));
                if(!e.available){action.setVisibility(View.GONE);return;}
                action.setText(R.string.open_video);action.setOnClickListener(v->a.play(e));
                LinearLayout controls=u.full(b,u.box(true),0);
                u.flex(controls,u.button("Share",false,()->a.share(Collections.singletonList(e))),0);
                u.flex(controls,u.button("Open Folder",false,()->a.folder(e)),0);
            }else{
                status.setText(Entry.reason(e.error));status.setTextColor(u.color(R.color.danger));
                action.setText(R.string.retry);action.setOnClickListener(v->a.retry(e));
                if(e.url.isEmpty())action.setVisibility(View.GONE);
                if(e.site.equals("YouTube") && !e.url.isEmpty())u.action(b,"Open in YouTube",()->a.openSite(e.url));
            }
        }
    }
    private void pause(boolean paused){
        ledger.edit(s->{s.paused=paused;if(!paused)s.running=true;});
    }
    void queue(){
        Ledger.Snapshot s=a.data;
        u.note(p,s.queue.size()+" waiting   ·   "+s.active+" of 2 slots in use",2);
        if(s.queue.isEmpty()){
            u.empty(p,R.drawable.ic_queue,"Queue is empty","Choose Add to queue when you analyze a video.","Add a video",()->a.show(0));
            if(!s.paused)return;
        }else{
            u.note(p,"Hold the arrows to drag within a priority, or tap to move. Active transfers stay in Downloads.",10);
            for(Entry e:s.queue)queueCard(e);
        }
        u.note(p,"Pausing stops new starts. Active downloads continue.",12);
        String title=s.paused?"Resume Queue":s.running?"Pause Queue":"Start Queue";
        u.flex(a.bar(),u.button(title,true,()->pause(s.running && !s.paused)),0).setId(R.id.queue_switch);
    }
    private void move(Entry from,Entry to){
        ledger.edit(s->{if(!s.move(from.id,to.id))ledger.warning.postValue("Only waiting items of the same priority can move.");});
    }
    private void queueCard(Entry e){
        LinearLayout b=u.panel(p,12),row=u.full(b,u.box(true),0);
        u.flex(row,u.text(e.title,16,u.ink,true),0);
        ImageView handle=u.tool(row,R.drawable.ic_move,"Move in queue",()->{
            List<Entry> group=new ArrayList<>();
            for(Entry x:a.data.queue)if(x.priority==e.priority)group.add(x);
            int index=group.indexOf(e);
            if(group.size()<2 || index<0){a.toast("No other waiting item at this priority.");return;}
            PopupMenu menu=new PopupMenu(a,row);
            if(index>0)menu.getMenu().add("Move up").setOnMenuItemClickListener(i->{move(e,group.get(index-1));return true;});
            if(index+1<group.size())menu.getMenu().add("Move down").setOnMenuItemClickListener(i->{move(e,group.get(index+1));return true;});
            menu.show();
        });
        handle.setOnLongClickListener(v->{
            a.dragging=v.startDragAndDrop(ClipData.newPlainText("Queue","move"),new View.DragShadowBuilder(b),e,0);
            return a.dragging;
        });
        b.setOnDragListener((v,event)->{
            if(!(event.getLocalState() instanceof Entry))return false;
            switch(event.getAction()){
                case DragEvent.ACTION_DRAG_ENTERED:v.setAlpha(.65f);break;
                case DragEvent.ACTION_DRAG_EXITED:v.setAlpha(1);break;
                case DragEvent.ACTION_DROP:move((Entry)event.getLocalState(),e);break;
                case DragEvent.ACTION_DRAG_ENDED:v.setAlpha(1);if(a.dragging){a.dragging=false;p.post(a::refresh);}break;
            }
            return true;
        });
        u.note(b,e.site+"   ·   "+(e.audioOnly?"MP3 · 128 kbps":e.selected().label),0);
        LinearLayout buttons=u.full(b,u.box(true),10);
        int[] fg={R.color.danger,R.color.accent,R.color.success},bg={R.color.rose,R.color.tint,R.color.mint};
        TextView chip=u.flex(buttons,u.button(PRIORITY[e.priority],false,()->edit(e)),0);
        chip.setTextColor(u.color(fg[e.priority]));chip.setBackground(u.bg(u.color(bg[e.priority]),14,0));
        chip.setContentDescription("Priority "+PRIORITY[e.priority]+". Edit");
        u.action(buttons,"Edit",()->edit(e));u.action(buttons,"Remove",()->ledger.cancel(e.id));
    }
    private void edit(Entry e){
        Dialog sheet=new Dialog(a);sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout content=u.box(false);content.setPadding(u.gap,u.gap,u.gap,u.gap);
        content.setBackground(u.bg(u.card,20,0));
        u.label(content,"Edit queued download",20,0);
        u.note(content,e.title,6);
        u.label(content,"Priority",16,16);
        LinearLayout row=u.full(content,u.box(true),8);
        Entry update=e.copy();
        Runnable highlight=()->{for(int i=0;i<3;i++)u.chosen((TextView)row.getChildAt(i),update.priority==i);};
        for(int i=0;i<3;i++){
            final int index=i;
            u.flex(row,u.button(PRIORITY[i],false,()->{update.priority=index;highlight.run();}),i==0?0:5);
        }
        highlight.run();
        a.formatOptions(content,update,()->{});
        u.full(content,u.button("Save changes",true,()->{
            ledger.edit(s->{
                Entry live=s.find(e.id);
                if(live==null || !live.state(WAIT)){ledger.warning.postValue("Only queued items can be edited.");return;}
                if(s.duplicate(update)){ledger.warning.postValue("These options are already queued.");return;}
                live.choice=update.choice;live.audioOnly=update.audioOnly;
                if(live.priority!=update.priority){
                    live.priority=update.priority;s.rows.remove(live);s.rows.add(live);s.order();
                }
            });
            sheet.dismiss();
        }),16).setId(R.id.confirm_pick);
        ScrollView scroll=new ScrollView(a);scroll.addView(content);sheet.setContentView(scroll);
        Window w=sheet.getWindow();w.setBackgroundDrawable(new ColorDrawable(0));w.setGravity(Gravity.BOTTOM);
        sheet.show();w.setLayout(MATCH_PARENT,WRAP_CONTENT);
    }
    void history(){
        DateFormat df=DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT);
        boolean any=false;
        for(Entry e:a.data.attempts){
            if(e.state(ACTIVE))continue;
            any=true;
            LinearLayout b=u.panel(p,10);
            u.label(b,e.title,15,0);
            u.note(b,e.status+"  ·  "+e.kind()+(e.created>0?"\n"+df.format(new Date(e.created)):""),5);
        }
        if(!any)u.empty(p,R.drawable.ic_history,"No history yet","Finished, failed and cancelled transfers appear here.",null,null);
    }
}
