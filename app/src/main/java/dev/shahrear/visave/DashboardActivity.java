package dev.shahrear.visave;

import android.Manifest;
import android.app.DownloadManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.*;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static dev.shahrear.visave.Entry.*;

public final class DashboardActivity extends MainScreenActivity {
    static final String[] NAMES={"Home","Downloads","Queue","My Library","History","Download"};
    static final int[] IDS={R.id.home,R.id.downloads,R.id.queue,R.id.library,R.id.history};
    static final int[] ICONS={R.drawable.ic_home,R.drawable.ic_save,R.drawable.ic_queue,R.drawable.ic_library,R.drawable.ic_history};
    Ui u;
    LinearLayout pages,top,dock,nav,summary,home;
    ScrollView scroll;
    EditText input;
    TextView feedback,analyze,youtube;
    Downloads model;
    Ledger.Snapshot data;
    LibraryPage library;
    TransferPages transfers;
    boolean dragging;
    final OnBackPressedCallback back=new OnBackPressedCallback(false){
        @Override public void handleOnBackPressed(){
            if(model.page==3 && !library.selected.isEmpty())library.clear();
            else show(0);
        }
    };

    private final ActivityResultLauncher<String> permission=registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),yes->{
                if(!yes && Build.VERSION.SDK_INT<29){toast(getString(R.string.storage_required));return;}
                submit();
            });
    final ActivityResultLauncher<Uri> folder=registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(),uri->{
                Entry e=model.detail.getValue();
                if(uri==null || e==null)return;
                try{
                    getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    e.tree=uri.toString();
                    show(5);
                }catch(RuntimeException ex){toast(getString(R.string.bad_folder));}
            });

    @Override int contentLayout(){return R.layout.dashboard;}
    @Override protected void onCreate(Bundle bundle){
        super.onCreate(bundle);
        u=new Ui(this);
        model=new ViewModelProvider(this).get(Downloads.class);
        pages=findViewById(R.id.pages);top=findViewById(R.id.top);nav=findViewById(R.id.navigation);
        dock=findViewById(R.id.dock);scroll=findViewById(R.id.screen_content);
        home=(LinearLayout)pages.getChildAt(0);summary=findViewById(R.id.summary);
        input=findViewById(R.id.video_link);feedback=findViewById(R.id.feedback);
        analyze=findViewById(R.id.analyze);
        library=new LibraryPage(this);transfers=new TransferPages(this);
        getOnBackPressedDispatcher().addCallback(this,back);
        setupHome();navigation();
        if(bundle==null && Intent.ACTION_SEND.equals(getIntent().getAction()))fill(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
        show(model.page==5 && model.detail.getValue()==null?0:model.page);
        model.message.observe(this,this::feedback);
        model.detail.observe(this,e->{if(e!=null && model.page==0)show(5);});
        model.ledger.current.observe(this,s->{
            Ledger.Snapshot old=data;data=s;
            if(dragging)return;
            if(old!=null && model.page!=1 && old.attempts.size()==s.attempts.size()
                    && old.active==s.active && old.completed==s.completed && old.storage==s.storage
                    && old.files.size()==s.files.size() && model.page!=2)return;
            refresh();
        });
        model.ledger.warning.observe(this,msg->{if(msg!=null){toast(msg);model.ledger.warning.setValue(null);}});
    }
    @Override protected void onStart(){super.onStart();model.ledger.refresh();}
    @Override protected void onResume(){super.onResume();if(model.page==3)model.ledger.refresh();}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void hideKeyboard(){
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(scroll.getWindowToken(),0);
        if(getCurrentFocus()!=null)getCurrentFocus().clearFocus();
    }
    private void navigation(){
        nav.setPadding(0,u.dp(4),0,u.dp(4));
        for(int i=0;i<5;i++){
            final int key=i;
            TextView t=u.flex(nav,u.button(i==3?"Library":NAMES[i],false,()->show(key)),0);
            t.setId(IDS[i]);t.setPadding(0,u.dp(6),0,u.dp(6));t.setTextSize(u.width()<365?10:11);
            t.setCompoundDrawablePadding(u.dp(4));
        }
    }
    void show(int page){
        if(page!=3)library.selected.clear();
        if(page!=5 && model.page==5)model.detail.setValue(null);
        model.page=page;back.setEnabled(page!=0);
        hideKeyboard();top.removeAllViews();pages.removeAllViews();dock.removeAllViews();
        for(int i=0;i<5;i++){
            TextView t=(TextView)nav.getChildAt(i);
            boolean active=i==(page==5?0:page);
            int color=active?u.violet:u.soft;
            t.setTextColor(color);t.setSelected(active);
            t.setCompoundDrawables(null,u.icon(ICONS[i],color,22),null,null);
            t.setBackground(active?u.bg(u.tint,16,0):null);
        }
        LinearLayout row=u.full(top,u.box(true),0);
        row.setPadding(u.gap,u.dp(8),u.gap,u.dp(6));
        if(page==0)u.add(row,u.glyph(R.drawable.ic_visave,0),u.dp(34),u.dp(34),0,0,0);
        if(page==5)u.tool(row,R.drawable.ic_back,"Back",()->show(0));
        TextView title=u.flex(row,u.text(page==0?"ViSave":NAMES[page],page==0?23:24,u.ink,true),page==0?10:0);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        u.tool(row,R.drawable.ic_gear,"Settings",()->startActivity(new Intent(this,SettingsActivity.class))).setId(R.id.settings);
        if(page==0)pages.addView(home);
        if(page==3)library.header();
        if(page==5)detail(model.detail.getValue());
        refresh();scroll.scrollTo(0,0);
        pages.setAlpha(.65f);pages.animate().alpha(1f).setDuration(140).start();
    }
    void refresh(){
        if(model.page==5)return;
        LinearLayout p=model.page==0?summary:pages;
        p.removeAllViews();dock.removeAllViews();
        if(data==null){u.add(p,new ProgressBar(this),u.touch,u.touch,0,16,0);return;}
        switch(model.page){
            case 0: overview();break;
            case 1: transfers.downloads();break;
            case 2: transfers.queue();break;
            case 3: library.render();break;
            case 4: transfers.history();break;
        }
    }
    private void fill(CharSequence s){
        if(s==null || s.length()==0){model.message.setValue(R.string.no_clip);return;}
        input.setText(ShareLink.fromText(s));input.setSelection(0);model.message.setValue(0);
    }
    private void setupHome(){
        LinearLayout hero=findViewById(R.id.hero);
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{u.tint,u.card,u.card});
        gradient.setCornerRadius(u.dim(R.dimen.radius));gradient.setStroke(u.dp(1),u.border);hero.setBackground(gradient);
        LinearLayout box=findViewById(R.id.url_box);
        box.setBackground(u.bg(u.card,14,u.border));box.setPadding(u.dp(12),0,u.dp(4),0);
        input.setCompoundDrawables(u.icon(R.drawable.ic_link,u.soft,20),null,null,null);input.setCompoundDrawablePadding(u.dp(8));
        TextView heading=u.text(getString(R.string.headline),u.width()<370?23:28,u.ink,true);
        heading.setLetterSpacing(-.035f);heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0,u.dp(3),0,u.dp(18));hero.addView(heading,0);
        analyze.setBackground(u.bg(u.violet,14,0));analyze.setTextColor(u.color(R.color.on_accent));
        analyze.setTextSize(16);analyze.setOnClickListener(v->{hideKeyboard();model.analyze(input.getText().toString());});
        input.setOnEditorActionListener((v,id,key)->{analyze.performClick();return true;});
        findViewById(R.id.paste).setOnClickListener(v->{
            ClipData data=getSystemService(ClipboardManager.class).getPrimaryClip();
            fill(data==null||data.getItemCount()==0?null:data.getItemAt(0).getText());
        });
        youtube=u.action(hero,getString(R.string.open_youtube),()->openSite(model.lastUrl));
        youtube.setVisibility(View.GONE);
        LinearLayout helper=u.full(hero,u.box(true),4);
        u.flex(helper,u.text("Public video links only",12,u.soft,false),0);
        u.action(helper,"Try sample",()->fill(getString(R.string.sample_url))).setId(R.id.sample);
        hero.setPadding(u.pad,u.pad,u.pad,u.dp(4));
    }
    private void feedback(int id){
        boolean checking=id==R.string.checking;
        input.setEnabled(!checking);analyze.setEnabled(!checking);analyze.setAlpha(checking?.6f:1);
        home.findViewById(R.id.sample).setEnabled(!checking);home.findViewById(R.id.paste).setEnabled(!checking);
        analyze.setText(checking?R.string.checking:R.string.analyze);
        feedback.setVisibility(id==0||checking?View.GONE:View.VISIBLE);
        if(id!=0)feedback.setText(id);
        feedback.setTextColor(u.color(R.color.danger));
        youtube.setVisibility(!checking && id!=0 && model.lastUrl.contains("youtube.com/watch")?View.VISIBLE:View.GONE);
    }
    private void overview(){
        LinearLayout stats=u.full(summary,u.box(true),16);stats.setGravity(Gravity.TOP);
        String[] titles={"Total Downloads","Completed","Storage Used"};
        int[] logos={R.drawable.ic_save,R.drawable.ic_check,R.drawable.ic_disk};
        int[] colors={u.violet,u.color(R.color.success),u.color(R.color.warning)};
        int[] fills={u.tint,u.color(R.color.mint),u.color(R.color.amber)};
        String[] values={""+data.attempts.size(),""+data.completed,u.size(data.storage)};
        for(int i=0;i<3;i++){
            LinearLayout b=u.add(stats,u.box(false),0,MATCH_PARENT,1,0,i==0?0:8);
            b.setBackgroundResource(R.drawable.panel);
            int space=u.dp(u.width()<370?8:12);
            b.setPadding(space,u.dp(14),space,u.dp(14));
            ImageView v=u.add(b,u.glyph(logos[i],colors[i]),u.dp(34),u.dp(34),0,0,0);
            v.setBackground(u.bg(fills[i],11,0));v.setPadding(u.dp(7),u.dp(7),u.dp(7),u.dp(7));
            TextView value=u.label(b,values[i],u.width()<370?16:19,10);
            value.setTypeface(Typeface.DEFAULT_BOLD);
            u.full(b,u.text(titles[i],u.width()<370?11:12,u.soft,false),4);
        }
        LinearLayout recent=u.full(summary,u.box(true),14);
        u.flex(recent,u.text("Recent downloads",18,u.ink,true),0);
        u.action(recent,"View All",()->{model.tab=1;show(1);}).setId(R.id.view_all);
        if(data.files.isEmpty())u.empty(summary,R.drawable.ic_film,"Your first video goes here","Paste a link or try the sample to get started.","Try sample",()->fill(getString(R.string.sample_url)));
        for(Entry e:data.files.subList(0,Math.min(3,data.files.size()))){
            LinearLayout row=u.full(summary,u.box(true),8);row.setBackgroundResource(R.drawable.panel);
            int d=u.dp(10);row.setPadding(d,d,d,d);
            u.add(row,u.thumb(e,54,false),u.dp(76),u.dp(54),0,0,0);
            LinearLayout info=u.flex(row,u.box(false),12);
            u.label(info,e.title,14,0);u.note(info,e.kind()+"  ·  "+u.size(e.size),4);
            u.tool(row,R.drawable.ic_play,"Play",()->play(e));
            row.setOnClickListener(v->play(e));
        }
        u.action(summary,"Open downloads",()->folder(null)).setId(R.id.open_downloads);
        u.note(summary,getString(R.string.folder_hint),0);
    }
    private void detail(Entry e){
        if(e==null)return;
        int h=Math.max(140,Math.min(236,(u.width()-40)*9/16));
        u.add(pages,u.thumb(e,h,false),MATCH_PARENT,u.dp(h),0,4,0);
        u.full(pages,u.text(e.site,14,u.violet,true),16);
        u.label(pages,e.title,19,5);
        TextView meta=u.note(pages,"",6);
        LinearLayout options=u.full(pages,u.box(false),0);
        TextView download=u.button("Download now",true,()->begin(e,false));
        Runnable update=()->{
            long estimate=e.audioOnly?(e.duration>0?e.duration*16:-1):e.selected().size;
            meta.setText("Duration  "+u.time(e.duration)+"    ·    Estimated size  "+u.size(estimate));
            download.setText(e.audioOnly?"Save MP3":"Download now");
        };
        formatOptions(options,e,update);
        u.label(pages,"Save to",18,18);
        TextView internal=u.full(pages,u.button("Internal Storage · Downloads/ViSave",false,()->{e.tree="";show(5);}),10);
        internal.setId(R.id.storage);u.chosen(internal,e.tree.isEmpty());
        String custom=e.tree.isEmpty()?"Custom Folder / SD Card":android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(e.tree))+" · Change";
        TextView other=u.full(pages,u.button(custom,false,()->folder.launch(null)),8);
        other.setId(R.id.choose_folder);u.chosen(other,!e.tree.isEmpty());
        u.note(pages,getString(R.string.folder_hint),10);
        LinearLayout row=bar();
        u.flex(row,u.button("Add to queue",false,()->begin(e,true)),0).setId(R.id.queue_add);
        u.flex(row,download,4).setId(R.id.download);
    }
    void formatOptions(LinearLayout parent,Entry e,Runnable changed){
        u.label(parent,"Download as",17,16);
        LinearLayout types=u.full(parent,u.box(true),9);
        TextView video=u.flex(types,u.button(getString(R.string.full_video),false,()->{}),0);
        TextView mp3=u.flex(types,u.button(getString(R.string.mp3_only),false,()->{}),8);
        video.setId(R.id.full_video);mp3.setId(R.id.audio_only);
        LinearLayout quality=u.full(parent,u.box(false),0);
        u.label(quality,"Quality",17,14);
        u.note(quality,"Format  ·  Auto",4);
        RadioGroup group=choices(quality,e);group.setId(R.id.quality_list);
        group.setOnCheckedChangeListener((g,id)->{
            if(id!=View.NO_ID){e.choice=g.indexOfChild(g.findViewById(id));changed.run();}
        });
        TextView note=u.note(parent,"MP3  ·  128 kbps\nOnly the audio file will be saved.",10);
        Runnable update=()->{
            u.chosen(video,!e.audioOnly);u.chosen(mp3,e.audioOnly);
            quality.setVisibility(e.audioOnly?View.GONE:View.VISIBLE);
            note.setVisibility(e.audioOnly?View.VISIBLE:View.GONE);
            changed.run();
        };
        video.setOnClickListener(v->{e.audioOnly=false;update.run();});
        mp3.setOnClickListener(v->{e.audioOnly=true;update.run();});
        update.run();
    }
    RadioGroup choices(LinearLayout p,Entry e){
        RadioGroup g=u.full(p,new RadioGroup(this),10);g.setBackgroundResource(R.drawable.panel);
        g.setPadding(u.dp(10),u.dp(6),u.dp(10),u.dp(6));
        for(Entry.Choice c:e.choices){
            RadioButton b=new RadioButton(this);b.setId(View.generateViewId());b.setMinHeight(u.touch);
            b.setTextColor(u.ink);b.setText(c.label+(c.size>0?"   ~"+u.size(c.size):""));
            g.addView(b,MATCH_PARENT,WRAP_CONTENT);
        }
        g.check(g.getChildAt(e.choice).getId());return g;
    }
    LinearLayout bar(){
        LinearLayout row=u.full(dock,u.box(true),0);
        row.setPadding(u.gap,u.dp(6),u.gap,u.dp(4));return row;
    }
    private void begin(Entry e,boolean later){
        model.pending=e;model.later=later;
        if(Build.VERSION.SDK_INT<29 && e.tree.isEmpty() && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=0)
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        else if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0 &&
                !getPreferences(0).getBoolean("asked",false)){
            getPreferences(0).edit().putBoolean("asked",true).apply();
            permission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }else submit();
    }
    private void submit(){
        if(model.pending==null)return;
        boolean queue=model.later || data!=null && (data.active>=2 || data.paused);
        model.ledger.add(model.pending,model.later);model.pending=null;
        input.setText("");model.tab=0;show(queue?2:1);
    }
    void retry(Entry e){show(0);fill(e.url);model.analyze(e.url,e.audioOnly);}
    void launch(Intent intent,int error){
        try{startActivity(intent);}catch(RuntimeException ex){toast(getString(error));}
    }
    void openSite(String url){launch(new Intent(Intent.ACTION_VIEW,Uri.parse(url)),R.string.cant_open);}
    void play(Entry e){
        launch(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(e.uri),e.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),R.string.cant_open);
    }
    void folder(Entry e){
        if(e==null || e.tree.isEmpty()){
            launch(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS),R.string.downloads_unavailable);return;
        }
        launch(new Intent(Intent.ACTION_VIEW).setDataAndType(Folder.root(e.tree),"vnd.android.document/directory")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),R.string.downloads_unavailable);
    }
    void share(List<Entry> entries){
        if(entries.isEmpty())return;
        ArrayList<Uri> uris=new ArrayList<>();
        boolean audio=false,video=false;
        for(Entry e:entries){
            uris.add(Uri.parse(e.uri));
            if(e.audioOnly)audio=true;else video=true;
        }
        Intent i=new Intent(uris.size()>1?Intent.ACTION_SEND_MULTIPLE:Intent.ACTION_SEND).setType(audio?(video?"*/*":"audio/mpeg"):"video/*");
        if(uris.size()>1)i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
        else i.putExtra(Intent.EXTRA_STREAM,uris.get(0));
        ClipData clip=ClipData.newRawUri("ViSave",uris.get(0));
        for(int k=1;k<uris.size();k++)clip.addItem(new ClipData.Item(uris.get(k)));
        i.setClipData(clip);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        launch(Intent.createChooser(i,"Share files"),R.string.cant_open);
    }
}
