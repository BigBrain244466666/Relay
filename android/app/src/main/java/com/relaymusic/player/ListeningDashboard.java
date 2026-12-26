package com.relaymusic.player;
import android.app.*;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.view.*;import android.widget.*;import org.json.JSONObject;import java.util.*;import java.text.SimpleDateFormat;
final class ListeningDashboard {
 static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 static LinearLayout col(Activity a){LinearLayout v=new LinearLayout(a);v.setOrientation(1);return v;}
 static TextView text(Activity a,String s,int size,int color){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(RelayDialog.isLight(a)?(color==0xffedf1f7?0xff182433:color==0xffaab8c8?0xff526173:color):color);v.setPadding(0,dp(a,4),0,dp(a,4));return v;}
 static void card(Activity a,View v,int color){GradientDrawable d=new GradientDrawable();d.setColor(RelayDialog.isLight(a)&&(color==0xff242c38||color==0xff202733)?0xffe8edf4:color);d.setCornerRadius(dp(a,14));v.setBackground(d);v.setPadding(dp(a,12),dp(a,8),dp(a,12),dp(a,8));}
 static int accent(Activity a){return a instanceof MainActivity?((MainActivity)a).dashboardAccent():0xffa8e6cc;}
 static void show(Activity a){ListeningStats s=new ListeningStats(a);LinearLayout body=col(a);body.setPadding(dp(a,16),dp(a,6),dp(a,16),dp(a,14));ScrollView sc=new ScrollView(a);sc.addView(body);Spinner range=new Spinner(a);String[] names={"Last 7 days","Today","This month","All time"};range.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,names));body.addView(range);LinearLayout data=col(a);body.addView(data);range.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){render(a,s,data,i);}});new RelayDialog(a).setTitle("Listening stats").setView(sc).setPositiveButton("Close",null).show();}
 static void render(Activity a,ListeningStats s,LinearLayout body,int range){body.removeAllViews();int tint=accent(a),fg=0xffedf1f7,muted=0xffaab8c8;Calendar cal=Calendar.getInstance();JSONObject month=s.months.optJSONObject(ListeningStats.currentMonth()),mt=month==null?null:month.optJSONObject("tracks");long all=0,plays=0;ArrayList<JSONObject> list=new ArrayList<>();JSONObject source=range==2?(mt==null?new JSONObject():mt):s.tracks;Iterator<String> it=source.keys();while(it.hasNext()){JSONObject t=source.optJSONObject(it.next());if(t!=null){all+=t.optLong("ms");plays+=t.optLong("plays");list.add(t);}}
 long[] days=new long[7];String[] labels=new String[7];long week=0,max=1;for(int i=0;i<7;i++){Calendar d=(Calendar)cal.clone();d.add(Calendar.DATE,i-6);days[i]=s.days.optLong(ListeningStats.day(d.getTime()));labels[i]=new SimpleDateFormat("EEE",Locale.getDefault()).format(d.getTime());week+=days[i];max=Math.max(max,days[i]);}
 long previous=0,peak=1;long[] history=new long[35];int active=0;
 for(int i=0;i<35;i++){
    Calendar d=(Calendar)cal.clone();d.add(Calendar.DATE,i-34);
    history[i]=s.days.optLong(ListeningStats.day(d.getTime()));
    if(history[i]>0)active++;
    peak=Math.max(peak,history[i]);if(i>=21&&i<28)previous+=history[i];
 }
 LinearLayout hero=col(a);panel(a,hero,tint);
 hero.addView(text(a,new String[]{"LAST 7 DAYS","TODAY","THIS MONTH","ALL TIME"}[range],11,muted));
 TextView metric=text(a,ListeningStats.duration(range==0?week:range==1?days[6]:all),34,tint);
 metric.setTypeface(null,Typeface.BOLD);hero.addView(metric);
 if(range==0&&previous>0)hero.addView(text(a,previous==week?"Same as last week":ListeningStats.duration(Math.abs(week-previous))+(week>previous?" more":" less")+" than last week",13,fg));
 if(range>=2)hero.addView(text(a,list.size()+" tracks · "+plays+" plays (10s+)",14,fg));
 body.addView(hero);body.addView(text(a,"Daily minutes · past week",15,fg));
 LinearLayout chart=new LinearLayout(a);chart.setGravity(Gravity.BOTTOM);
 for(int i=0;i<7;i++){
    LinearLayout bar=col(a);bar.setGravity(Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
    TextView value=text(a,days[i]==0?"–":Long.toString(Math.max(1,Math.round(days[i]/60000.0))),10,muted);bar.addView(value);
    View fill=new View(a);GradientDrawable tube=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{tint,(tint&0xffffff)|0x68000000});
    tube.setCornerRadius(dp(a,5));fill.setBackground(tube);
    bar.addView(fill,new LinearLayout.LayoutParams(dp(a,18),dp(a,Math.max(2,(int)(75*days[i]/max)))));
    grow(a,fill,true);TextView label=text(a,labels[i],11,i==6?tint:muted);label.setSingleLine();bar.addView(label);
    bar.setContentDescription(labels[i]+" "+ListeningStats.duration(days[i]));
    chart.addView(bar,new LinearLayout.LayoutParams(0,dp(a,124),1));
 }
 body.addView(chart);
 LinearLayout activity=col(a);panel(a,activity,tint);
 TextView detail=text(a,active+" active days · past 5 weeks",14,fg);activity.addView(detail);
 LinearLayout grid=new LinearLayout(a);
 for(int w=0;w<5;w++){
    LinearLayout block=col(a);
    for(int day=0;day<7;day++){
        int i=w*7+day;
        View tile=new View(a);
        GradientDrawable cell=new GradientDrawable();cell.setCornerRadius(dp(a,3));
        cell.setColor((tint&0xffffff)|((history[i]>0?60+(int)(195*Math.sqrt((double)history[i]/peak)):20)<<24));tile.setBackground(cell);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(a,7));lp.setMargins(dp(a,2),dp(a,1),dp(a,2),dp(a,1));block.addView(tile,lp);
    }
    final int start=w*7;long sum=0;for(int k=start;k<start+7;k++)sum+=history[k];
    Calendar date=(Calendar)cal.clone();date.add(Calendar.DATE,start-34);
    final String summary="Week of "+new SimpleDateFormat("MMM d",Locale.getDefault()).format(date.getTime())+" · "+ListeningStats.duration(sum);
    block.setContentDescription(summary);block.setOnClickListener(v->detail.setText(summary));
    grid.addView(block,new LinearLayout.LayoutParams(0,-2,1));
 }
 activity.addView(grid);body.addView(activity);
 TextView title=text(a,range==2?"This month":"All-time rankings",17,fg);
 title.setTypeface(null,Typeface.BOLD);body.addView(title);
 LinearLayout tabs=new LinearLayout(a),rows=col(a);body.addView(tabs);body.addView(rows);
 String[] labelsRank={"Tracks","Artists","Plays"};
 for(int k=0;k<3;k++){
    final int mode=k;TextView b=text(a,labelsRank[k],14,fg);b.setGravity(Gravity.CENTER);b.setClickable(true);b.setFocusable(true);
    tabs.addView(b,new LinearLayout.LayoutParams(0,dp(a,44),1));
    b.setOnClickListener(v->{
        for(int j=0;j<tabs.getChildCount();j++){
            TextView t=(TextView)tabs.getChildAt(j);t.setTextColor(j==mode?tint:RelayDialog.isLight(a)?0xff526173:muted);t.setSelected(j==mode);
            t.setTypeface(null,j==mode?Typeface.BOLD:Typeface.NORMAL);
        }
        ranks(a,rows,list,mode,tint,fg,muted);
    });
 }
 tabs.getChildAt(0).performClick();
 body.addView(text(a,"Only playback on this device counts.",12,muted));
 }
 static void panel(Activity a,View v,int tint){
    int paper=RelayDialog.isLight(a)?0xfff3f7fb:0xff1c2736;
    GradientDrawable shape=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{tintedSurface(paper,tint),paper});
    shape.setCornerRadius(dp(a,18));shape.setStroke(dp(a,1),(tint&0xffffff)|0x50000000);
    v.setBackground(shape);v.setPadding(dp(a,15),dp(a,12),dp(a,15),dp(a,12));
 }
 static int tintedSurface(int bg,int fg){return Color.rgb((Color.red(bg)*6+Color.red(fg))/7,(Color.green(bg)*6+Color.green(fg))/7,(Color.blue(bg)*6+Color.blue(fg))/7);}
 static void grow(Activity a,View v,boolean vertical){
    if(!android.animation.ValueAnimator.areAnimatorsEnabled()||a.getSharedPreferences("relay",0).getBoolean("reduceMotion",false))return;
    v.setPivotX(0);v.setPivotY(v.getLayoutParams().height);
    if(vertical)v.setScaleY(.35f);else v.setScaleX(.35f);
    v.animate().scaleX(1).scaleY(1).setDuration(230).start();
 }
 static void ranks(Activity a,LinearLayout body,ArrayList<JSONObject> list,int mode,int tint,int fg,int muted){
    body.removeAllViews();ArrayList<JSONObject> order=new ArrayList<>(list);
    if(mode==1){
        LinkedHashMap<String,JSONObject> artists=new LinkedHashMap<>();
        for(JSONObject t:list)try{
            String artist=t.optString("artist","").trim();if(artist.isEmpty())artist="Unknown artist";
            JSONObject group=artists.get(artist);if(group==null){group=new JSONObject().put("title",artist);artists.put(artist,group);}
            group.put("ms",group.optLong("ms")+t.optLong("ms"));group.put("count",group.optInt("count")+1);
        }catch(org.json.JSONException ignored){}
        order=new ArrayList<>(artists.values());
    }
    String key=mode==2?"plays":"ms";order.removeIf(t->t.optLong(key)<=0);order.sort((x,y)->Long.compare(y.optLong(key),x.optLong(key)));
    if(order.isEmpty())body.addView(text(a,"No listening data yet.",14,muted));
    for(int i=0;i<Math.min(10,order.size());i++){
        JSONObject t=order.get(i);LinearLayout item=col(a);TextView name=text(a,(i+1)+".  "+t.optString("title","Unknown track"),15,fg);
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);item.addView(name);
        item.addView(text(a,(mode==1?t.optInt("count")+" tracks":t.optString("artist"))+" · "+(mode==2?t.optLong("plays")+" plays":ListeningStats.duration(t.optLong("ms"))),12,muted));
        LinearLayout rail=new LinearLayout(a);rail.setWeightSum(1);View bar=new View(a);bar.setBackgroundColor(tint);
        rail.addView(bar,new LinearLayout.LayoutParams(0,dp(a,3),(float)t.optLong(key)/order.get(0).optLong(key)));
        item.addView(rail);grow(a,bar,false);card(a,item,0xff202733);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(a,7);body.addView(item,lp);
    }
 }
}
