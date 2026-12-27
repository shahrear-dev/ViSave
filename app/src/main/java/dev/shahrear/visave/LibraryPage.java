package dev.shahrear.visave;

import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;

final class LibraryPage {
    final DashboardActivity a;
    final Downloads m;
    final Ui u;
    final Set<String> selected=new LinkedHashSet<>();
    final String[] sorts={"Newest","Oldest","Largest","Name"};
    TextView stats;

    LibraryPage(DashboardActivity a){this.a=a;m=a.model;u=a.u;}
    void header(){
        LinearLayout head=u.full(a.top,u.box(false),0);head.setPadding(u.gap,0,u.gap,u.dp(6));
        stats=u.note(head,"",0);
        EditText search=u.full(head,new EditText(a),10);
        search.setId(R.id.search);search.setSingleLine();search.setMinHeight(u.touch);
        search.setHint("Search titles");search.setTextSize(15);search.setTextColor(u.ink);search.setHintTextColor(u.soft);
        search.setBackground(u.bg(u.card,14,u.border));search.setPadding(u.pad,0,u.pad,0);
        search.setCompoundDrawables(u.icon(R.drawable.ic_search,u.soft,20),null,null,null);
        search.setCompoundDrawablePadding(u.dp(10));search.setText(m.search);
        search.addTextChangedListener(new TextWatcher(){
            @Override public void onTextChanged(CharSequence text,int start,int before,int count){
                m.search=text.toString();a.refresh();a.scroll.scrollTo(0,0);
            }
            @Override public void beforeTextChanged(CharSequence text,int s,int n,int after){}
            @Override public void afterTextChanged(Editable e){}
        });
    }
    void clear(){selected.clear();a.refresh();}
    void toggle(Entry e){if(!selected.add(e.id))selected.remove(e.id);a.refresh();}
    AlertDialog confirm(List<Entry> files){
        Set<String> ids=new HashSet<>();for(Entry e:files)ids.add(e.id);
        return new AlertDialog.Builder(a).setTitle(files.size()==1?"Delete file?":"Delete "+ids.size()+" files?")
                .setMessage("This removes the selected files from storage. Download history will stay.")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(dialog,id)->{
                    m.ledger.delete(ids);selected.clear();
                }).show();
    }
    static List<Entry> results(List<Entry> files,String query,String filter,int sort){
        List<Entry> list=new ArrayList<>();
        for(Entry e:files) if(("All".equals(filter)||filter.equals(e.site)) &&
                e.title.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT)))list.add(e);
        if(sort==1)list.sort(Comparator.comparingLong(e->e.finished));
        else if(sort==2)list.sort((x,y)->Long.compare(y.size,x.size));
        else if(sort==3)list.sort((x,y)->x.title.compareToIgnoreCase(y.title));
        else list.sort((x,y)->Long.compare(y.finished,x.finished));
        return list;
    }
    void render(){
        List<Entry> files=a.data.files;
        int audio=0;
        for(Entry e:files)if(e.audioOnly)audio++;
        String counts=audio==0?"Total videos  "+files.size():"Videos  "+(files.size()-audio)+"  ·  MP3  "+audio;
        stats.setText(counts+"    ·    Storage used  "+u.size(a.data.storage));
        LinearLayout p=a.pages;
        Set<String> sites=new LinkedHashSet<>();
        List<Entry> picked=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(Entry e:files){
            sites.add(e.site);ids.add(e.id);
            if(selected.contains(e.id))picked.add(e);
        }
        selected.retainAll(ids);
        if(!sites.contains(m.filter))m.filter="All";
        if(files.isEmpty()){
            u.empty(p,R.drawable.ic_library,"Your library is empty","Saved files will appear here. If a file is on an SD card, reconnect it.","Add a video",()->a.show(0));
            return;
        }
        LinearLayout strip=u.strip(p,6);
        List<String> filters=new ArrayList<>();filters.add("All");
        for(String s:new String[]{"Facebook","Instagram","TikTok","YouTube","Direct"})if(sites.remove(s))filters.add(s);
        filters.addAll(sites);
        for(String s:filters){
            TextView chip=u.add(strip,u.button(s,false,()->{m.filter=s;a.refresh();}),WRAP_CONTENT,WRAP_CONTENT,0,0,strip.getChildCount()==0?0:7);
            chip.setMinWidth(u.touch);u.chosen(chip,m.filter.equals(s));
        }
        LinearLayout tools=u.full(p,u.box(true),2);
        List<Entry> list=results(files,m.search,m.filter,m.sort);
        if(!picked.isEmpty()){
            u.flex(tools,u.text(picked.size()+" selected",14,u.violet,true),0);
            u.action(tools,"Clear",this::clear);
            LinearLayout bar=a.bar();
            u.flex(bar,u.button("Share",true,()->a.share(picked)),0);
            u.flex(bar,u.button("Delete",false,()->confirm(picked)),4).setTextColor(u.color(R.color.danger));
        }else u.flex(tools,u.text("Hold to select",12,u.soft,false),0);
        TextView order=u.action(tools,sorts[m.sort]+"  ▾",this::sortMenu);order.setId(R.id.order);
        if(list.isEmpty())u.empty(p,R.drawable.ic_search,"No matching files","Try a different title or platform.","Clear filters",()->{m.search="";m.filter="All";a.show(3);});
        LinearLayout row=null;
        for(int i=0;i<list.size();i++){
            if(i%2==0){row=u.full(p,u.box(true),10);row.setGravity(Gravity.TOP);}
            tile(row,list.get(i),i%2==0?0:10);
        }
        if(list.size()%2!=0)u.flex(row,new Space(a),10);
    }
    void sortMenu(){
        PopupMenu menu=new PopupMenu(a,a.findViewById(R.id.order));
        for(int i=0;i<sorts.length;i++)menu.getMenu().add(0,i,0,sorts[i]);
        menu.setOnMenuItemClickListener(item->{m.sort=item.getItemId();a.refresh();return true;});menu.show();
    }
    void tile(LinearLayout row,Entry e,int margin){
        boolean on=selected.contains(e.id);
        // A row containing a single tile and a spacer must still measure its content.
        LinearLayout b=u.add(row,u.box(false),0,WRAP_CONTENT,1,0,margin);
        b.setTag("video:"+e.id);
        b.setBackground(u.bg(on?u.tint:u.card,16,on?u.violet:u.border));
        int d=u.dp(7);b.setPadding(d,d,d,d);
        int h=Math.min(195,Math.max(84,(u.width()-78)*9/32));
        FrameLayout image=u.add(b,u.thumb(e,h,true),MATCH_PARENT,u.dp(h),0,0,0);
        if(e.audioOnly){
            TextView badge=u.text(" MP3 ",12,u.color(R.color.on_accent),true);
            badge.setBackground(u.bg(u.violet,5,0));badge.setPadding(u.dp(4),u.dp(3),u.dp(4),u.dp(3));
            image.addView(badge,new FrameLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT,Gravity.START|Gravity.BOTTOM));
        }
        if(on){
            ImageView check=u.glyph(R.drawable.ic_check,u.violet);check.setBackground(u.bg(u.card,18,0));
            image.addView(check,new FrameLayout.LayoutParams(u.dp(32),u.dp(32),Gravity.START|Gravity.TOP));
        }
        u.label(b,e.title,14,9);
        LinearLayout foot=u.full(b,u.box(true),1);
        u.flex(foot,u.text(u.size(e.size)+"  ·  "+u.time(e.duration),12,u.soft,false),0);
        ImageView more=u.tool(foot,R.drawable.ic_more,"File options",()->{});
        more.setOnClickListener(v->{
            PopupMenu popup=new PopupMenu(a,v);
            for(String s:new String[]{"Play","Share","Delete","Open Folder"})popup.getMenu().add(s);
            popup.setOnMenuItemClickListener(i->{
                switch(i.getTitle().toString()){
                    case "Play":a.play(e);break;
                    case "Share":a.share(Collections.singletonList(e));break;
                    case "Delete":confirm(Collections.singletonList(e));break;
                    case "Open Folder":a.folder(e);break;
                }
                return true;
            });popup.show();
        });
        b.setOnLongClickListener(v->{toggle(e);return true;});
        b.setOnClickListener(v->{if(selected.isEmpty())a.play(e);else toggle(e);});
    }
}
