package com.relaymusic.player;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
/** Relay palette and rounded surface for native dialogs, with themed action rows. */
final class RelayDialog extends AlertDialog.Builder {
    RelayDialog(Context c){super(c,R.style.RelayDialogTheme);}
    @Override public AlertDialog.Builder setItems(CharSequence[] items,DialogInterface.OnClickListener listener){
        ArrayAdapter<CharSequence> adapter=new ArrayAdapter<CharSequence>(getContext(),android.R.layout.simple_list_item_1,items){@Override public View getView(int position,View convert,ViewGroup parent){TextView v=(TextView)super.getView(position,convert,parent);v.setTextColor(0xfff1f6fa);v.setTextSize(15);v.setMinHeight((int)(48*getContext().getResources().getDisplayMetrics().density));return v;}};return super.setAdapter(adapter,listener);}
    @Override public AlertDialog show(){AlertDialog dialog=super.show();Window w=dialog.getWindow();if(w!=null){GradientDrawable bg=new GradientDrawable();bg.setColor(0xff191f29);bg.setCornerRadius(18*getContext().getResources().getDisplayMetrics().density);bg.setStroke(1,0xff354252);w.setBackgroundDrawable(bg);}for(int key:new int[]{DialogInterface.BUTTON_POSITIVE,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_NEUTRAL}){Button b=dialog.getButton(key);if(b!=null){b.setAllCaps(false);b.setTextColor(key==DialogInterface.BUTTON_POSITIVE?0xff9cefce:0xffd0dce8);}}return dialog;}
}
