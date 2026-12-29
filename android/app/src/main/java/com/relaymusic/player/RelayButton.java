package com.relaymusic.player;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.Button;

/** Draw player controls consistently even when the system font uses emoji. */
final class RelayButton extends Button {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    RelayButton(Context context){super(context);}
    @Override protected void onDraw(Canvas canvas){
        CharSequence label=getText();
        if(label.length()!=1||"▶Ⅱ⏭⏮⋯⌕⚙■⇉⤨↻".indexOf(label.charAt(0))<0){super.onDraw(canvas);return;}
        float size=Math.min(Math.min(getWidth(),getHeight())*.54f,getResources().getDisplayMetrics().density*26);
        int saved=canvas.save();
        canvas.translate((getWidth()-size)/2,(getHeight()-size)/2);
        canvas.scale(size/24,size/24);
        drawIcon(canvas,pen,path,label.toString(),getCurrentTextColor());
        canvas.restoreToCount(saved);
    }
    static Drawable navigation(String key,int size,Button owner){
        Drawable icon=new Drawable(){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path path=new Path();
            @Override public void draw(Canvas canvas){
                int saved=canvas.save();
                Rect b=getBounds();
                canvas.translate(b.left,b.top);
                canvas.scale(b.width()/24f,b.height()/24f);
                drawIcon(canvas,p,path,key,owner.getCurrentTextColor());
                canvas.restoreToCount(saved);
            }
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
            @Override public void setAlpha(int a){p.setAlpha(a);}
            @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
        };
        icon.setBounds(0,0,size,size);return icon;
    }
    private static void drawIcon(Canvas c,Paint p,Path path,String key,int color){
        p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);
        p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);path.rewind();
        switch(key){
            case "↻":
                c.drawArc(4,4,20,20,-55,290,false,p);c.drawLine(16.6f,5.5f,21,5.5f,p);c.drawLine(21,5.5f,21,1.7f,p);break;
            case "⇉":case "⤨":
                for(int y:new int[]{7,17}){
                    int end=key.equals("⇉")?y:24-y;
                    path.moveTo(3,y);path.cubicTo(12,y,12,end,20,end);
                    path.moveTo(17,end-3);path.lineTo(20,end);path.lineTo(17,end+3);
                }c.drawPath(path,p);break;
            case "discover":
                c.drawCircle(12,12,9.3f,p);path.moveTo(16,8);path.lineTo(13.5f,13.5f);path.lineTo(8,16);path.lineTo(10.5f,10.5f);path.close();c.drawPath(path,p);break;
            case "library":
                c.drawRoundRect(3,4,7,20,1,1,p);c.drawLine(11,4,11,20,p);c.drawLine(15,5,20,19,p);break;
            case "downloads":
                c.drawLine(12,3,12,15,p);c.drawLine(7,10,12,15,p);c.drawLine(17,10,12,15,p);
                path.moveTo(4,15);path.lineTo(4,20);path.lineTo(20,20);path.lineTo(20,15);c.drawPath(path,p);break;
            case "devices":
                path.moveTo(11,17);path.lineTo(2,17);path.lineTo(2,5);path.lineTo(18,5);path.lineTo(18,7);c.drawPath(path,p);
                c.drawLine(6,20,11,20,p);c.drawRoundRect(14,9,22,21,1.5f,1.5f,p);break;
            case "⚙":
                for(int y=6;y<=18;y+=6){int x=y==12?15:9;c.drawLine(3,y,x-2,y,p);c.drawLine(x+2,y,21,y,p);c.drawCircle(x,y,2,p);}break;
            case "⌕":c.drawCircle(10,10,6.7f,p);c.drawLine(15,15,21,21,p);break;
            case "⋯":p.setStyle(Paint.Style.FILL);for(int x=5;x<21;x+=7)c.drawCircle(x,12,1.7f,p);break;
            case "■":p.setStyle(Paint.Style.FILL);c.drawRoundRect(5,5,19,19,2,2,p);break;
            case "Ⅱ":p.setStyle(Paint.Style.FILL);c.drawRoundRect(5,4,10,20,1,1,p);c.drawRoundRect(14,4,19,20,1,1,p);break;
            default:
                if(key.equals("⏮"))c.scale(-1,1,12,12);
                if(!key.equals("▶")){c.drawLine(20,5,20,19,p);c.translate(-2,0);}
                p.setStyle(Paint.Style.FILL_AND_STROKE);path.moveTo(6,4.5f);path.lineTo(19,12);path.lineTo(6,19.5f);path.close();c.drawPath(path,p);
        }
    }
}
