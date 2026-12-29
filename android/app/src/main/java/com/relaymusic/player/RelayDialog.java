package com.relaymusic.player;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
/** Relay palette and rounded surface for native dialogs, with themed action rows. */
final class RelayDialog extends AlertDialog.Builder {
    private final Context owner;
    RelayDialog(Context c){super(c,isLight(c)?R.style.RelayLightDialogTheme:R.style.RelayDialogTheme);owner=c;}
    static boolean isLight(Context c){return c instanceof MainActivity&&((MainActivity)c).isLightAppearance();}
    @Override public AlertDialog.Builder setItems(CharSequence[] items,DialogInterface.OnClickListener listener){
        ArrayAdapter<CharSequence> adapter=new ArrayAdapter<CharSequence>(getContext(),android.R.layout.simple_list_item_1,items){@Override public View getView(int position,View convert,ViewGroup parent){TextView v=(TextView)super.getView(position,convert,parent);v.setTextColor(isLight(owner)?0xff182433:0xffedf1f7);v.setTextSize(15);v.setPadding((int)(20*getContext().getResources().getDisplayMetrics().density),0,(int)(20*getContext().getResources().getDisplayMetrics().density),0);v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight((int)(48*getContext().getResources().getDisplayMetrics().density));return v;}};return super.setAdapter(adapter,listener);}
    @Override public AlertDialog.Builder setSingleChoiceItems(CharSequence[] values,int current,DialogInterface.OnClickListener listener){
        ArrayAdapter<CharSequence> adapter=new ArrayAdapter<CharSequence>(getContext(),android.R.layout.simple_list_item_1,values){
            public View getView(int at,View view,ViewGroup parent){
                TextView line=(TextView)super.getView(at,view,parent);
                int accent=owner instanceof MainActivity?((MainActivity)owner).dashboardAccent():0xff55baa9;
                float density=owner.getResources().getDisplayMetrics().density;
                line.setText((at==current?"✓   ":"     ")+values[at]);line.setSingleLine(false);line.setMinHeight((int)(50*density));
                line.setPaddingRelative((int)(18*density),(int)(9*density),(int)(18*density),(int)(9*density));
                line.setTextColor(at==current?accent:isLight(owner)?0xff1a3447:0xffe7f6ff);
                line.setBackgroundColor(at==current?(accent&0xffffff)|0x18000000:0);return line;
            }
        };
        return super.setSingleChoiceItems(adapter,current,listener);
    }
    @Override public AlertDialog show(){AlertDialog dialog=super.show();Window w=dialog.getWindow();if(w!=null){GradientDrawable bg=new GradientDrawable();int tint=owner instanceof MainActivity?((MainActivity)owner).dashboardAccent():0xff8cdcc9;
        int base=isLight(owner)?0xfff9fbfe:0xff171e2a;
        bg.setOrientation(GradientDrawable.Orientation.TL_BR);
        bg.setColors(new int[]{ListeningDashboard.tintedSurface(base,tint),base,base});
        bg.setStroke(Math.max(1,Math.round(owner.getResources().getDisplayMetrics().density)),(tint&0xffffff)|0x56000000);bg.setCornerRadius(24*getContext().getResources().getDisplayMetrics().density);w.setBackgroundDrawable(bg);}for(int key:new int[]{DialogInterface.BUTTON_POSITIVE,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_NEUTRAL}){Button b=dialog.getButton(key);if(b!=null){b.setAllCaps(false);b.setMinHeight((int)(44*getContext().getResources().getDisplayMetrics().density));b.setTextColor(key==DialogInterface.BUTTON_POSITIVE?ListeningDashboard.accent(owner instanceof android.app.Activity?(android.app.Activity)owner:null):(isLight(owner)?0xff526173:0xffd0dce8));}}return dialog;}
}
