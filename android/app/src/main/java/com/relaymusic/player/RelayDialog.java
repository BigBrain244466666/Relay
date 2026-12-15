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
    RelayDialog(Context c){super(c,R.style.RelayDialogTheme);owner=c;}
    @Override public AlertDialog.Builder setItems(CharSequence[] items,DialogInterface.OnClickListener listener){
        ArrayAdapter<CharSequence> adapter=new ArrayAdapter<CharSequence>(getContext(),android.R.layout.simple_list_item_1,items){@Override public View getView(int position,View convert,ViewGroup parent){TextView v=(TextView)super.getView(position,convert,parent);v.setTextColor(0xffedf1f7);v.setTextSize(15);v.setPadding((int)(20*getContext().getResources().getDisplayMetrics().density),0,(int)(20*getContext().getResources().getDisplayMetrics().density),0);v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight((int)(48*getContext().getResources().getDisplayMetrics().density));return v;}};return super.setAdapter(adapter,listener);}
    @Override public AlertDialog show(){AlertDialog dialog=super.show();Window w=dialog.getWindow();if(w!=null){GradientDrawable bg=new GradientDrawable();bg.setColor(0xff1c232e);bg.setCornerRadius(24*getContext().getResources().getDisplayMetrics().density);w.setBackgroundDrawable(bg);}for(int key:new int[]{DialogInterface.BUTTON_POSITIVE,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_NEUTRAL}){Button b=dialog.getButton(key);if(b!=null){b.setAllCaps(false);b.setMinHeight((int)(44*getContext().getResources().getDisplayMetrics().density));b.setTextColor(key==DialogInterface.BUTTON_POSITIVE?ListeningDashboard.accent(owner instanceof android.app.Activity?(android.app.Activity)owner:null):0xffd0dce8);}}return dialog;}
}
