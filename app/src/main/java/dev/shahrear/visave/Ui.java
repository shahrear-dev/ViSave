package dev.shahrear.visave;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.text.format.Formatter;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

final class Ui {
    final Context c;
    final int gap,pad,ink,soft,violet,tint,card,border,touch;
    Ui(Context context){
        c=context;
        gap=dim(R.dimen.gutter);pad=dim(R.dimen.inset);touch=dim(R.dimen.touch);
        ink=color(R.color.primary_text);soft=color(R.color.secondary_text);
        violet=color(R.color.accent);tint=color(R.color.tint);card=color(R.color.card);border=color(R.color.border);
    }
    int dim(int id){return c.getResources().getDimensionPixelSize(id);}
    int color(int id){return c.getColor(id);}
    int dp(int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    int width(){return c.getResources().getConfiguration().screenWidthDp;}
    GradientDrawable bg(int fill,int radius,int stroke){
        GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(dp(radius));
        if(stroke!=0)b.setStroke(dp(1),stroke);
        return b;
    }
    LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(c);l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    <T extends View> T add(LinearLayout parent,T v,int width,int height,float weight,int top,int start){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height,weight);
        p.topMargin=dp(top);p.setMarginStart(dp(start));parent.addView(v,p);return v;
    }
    <T extends View> T full(LinearLayout parent,T v,int top){return add(parent,v,MATCH_PARENT,WRAP_CONTENT,0,top,0);}
    <T extends View> T flex(LinearLayout parent,T v,int start){return add(parent,v,0,WRAP_CONTENT,1,0,start);}
    LinearLayout panel(LinearLayout p,int top){
        LinearLayout b=full(p,box(false),top);b.setBackgroundResource(R.drawable.panel);
        b.setPadding(pad,pad,pad,pad);return b;
    }
    TextView text(String str,int sp,int color,boolean medium){
        TextView t=new TextView(c);
        t.setText(str);t.setTextColor(color);t.setTextSize(sp);
        t.setTypeface(Typeface.create(medium?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }
    TextView label(LinearLayout b,String str,int size,int top){
        return full(b,text(str,size,ink,true),top);
    }
    TextView note(LinearLayout b,String str,int top){
        return full(b,text(str,13,soft,false),top);
    }
    Drawable icon(int res,int shade,int size){
        Drawable d=c.getDrawable(res).mutate();
        if(shade!=0)d.setTint(shade);
        d.setBounds(0,0,dp(size),dp(size));return d;
    }
    ImageView glyph(int res,int shade){
        ImageView v=new ImageView(c);v.setImageDrawable(icon(res,shade,22));return v;
    }
    ImageView tool(LinearLayout p,int res,String title,Runnable click){
        ImageView v=add(p,glyph(res,ink),touch,touch,0,0,0);
        v.setScaleType(ImageView.ScaleType.CENTER);v.setContentDescription(title);
        v.setOnClickListener(x->click.run());return v;
    }
    TextView button(String name,boolean primary,Runnable click){
        TextView t=text(name,primary?15:13,primary?color(R.color.on_accent):violet,true);
        t.setGravity(Gravity.CENTER);t.setMinHeight(touch);t.setPadding(dp(9),dp(6),dp(9),dp(6));
        if(primary)t.setBackground(bg(violet,14,0));
        t.setOnClickListener(v->click.run());return t;
    }
    TextView action(LinearLayout parent,String label,Runnable click){
        return add(parent,button(label,false,click),WRAP_CONTENT,WRAP_CONTENT,0,0,0);
    }
    void chosen(TextView v,boolean selected){
        v.setBackground(bg(selected?tint:card,13,selected?violet:border));
        v.setTextColor(selected?violet:soft);v.setSelected(selected);
    }
    LinearLayout strip(LinearLayout parent,int top){
        HorizontalScrollView h=full(parent,new HorizontalScrollView(c),top);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout l=box(true);h.addView(l);return l;
    }
    FrameLayout thumb(Entry e,int height,boolean play){
        FrameLayout f=new FrameLayout(c);f.setBackground(bg(tint,13,0));f.setClipToOutline(true);
        f.setMinimumHeight(dp(height));
        f.addView(glyph(e.audioOnly?R.drawable.ic_audio:R.drawable.ic_film,violet),new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.CENTER));
        ImageView v=new ImageView(c);v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(v,new FrameLayout.LayoutParams(MATCH_PARENT,dp(height)));
        if(!e.audioOnly && (e.available || e.state(Entry.WAIT)))Thumbnails.load(v,e);
        if(play && !e.audioOnly){
            ImageView p=glyph(R.drawable.ic_play,Color.WHITE);p.setScaleType(ImageView.ScaleType.CENTER);
            p.setBackground(bg(0x990D0B20,24,0));
            f.addView(p,new FrameLayout.LayoutParams(dp(38),dp(38),Gravity.CENTER));
        }
        return f;
    }
    void empty(LinearLayout parent,int icon,String title,String help,String action,Runnable go){
        LinearLayout b=panel(parent,12);b.setGravity(Gravity.CENTER);
        ImageView v=add(b,glyph(icon,violet),dp(56),dp(56),0,8,0);
        v.setBackground(bg(tint,20,0));v.setPadding(dp(14),dp(14),dp(14),dp(14));
        label(b,title,17,12).setGravity(Gravity.CENTER);
        note(b,help,6).setGravity(Gravity.CENTER);
        if(go!=null)action(b,action,go);
    }
    String size(long n){return n<0?"Unknown":Formatter.formatShortFileSize(c,n);}
    String time(long ms){
        if(ms<=0)return "Unknown";
        long s=ms/1000;
        return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
}
