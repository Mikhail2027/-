package ru.saunacontrol.sizetest;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.*;

@SuppressWarnings("deprecation")
final class SteamView extends View {
    private final Movie steam;
    private final Bitmap room,wall;
    private final Paint photo=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint plume=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shade=new Paint();
    private final Rect area=new Rect();
    private int level,count;
    private static final int[] left={423,302,185},right={539,412,289};
    private final Rect from=new Rect(),to=new Rect();
    private void hideBroom(Canvas c,int slot){
        from.set(left[slot],0,right[slot],179);
        to.set(left[slot],0,right[slot],179);
        c.drawBitmap(wall,from,to,photo);
    }
    private long until,started;
    SteamView(Context c){
        super(c);
        try(InputStream gif=c.getAssets().open("steam.gif");InputStream image=c.getAssets().open("room.webp")){
            steam=Movie.decodeStream(new BufferedInputStream(gif));
            room=BitmapFactory.decodeStream(image);
            try(InputStream clean=c.getAssets().open("wall.webp")){wall=BitmapFactory.decodeStream(clean);}
        }catch(IOException ex){throw new IllegalStateException(ex);}
        setLayerType(LAYER_TYPE_SOFTWARE,null);
        plume.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        area.set(0,0,w,h);
        if(w>0)shade.setShader(new LinearGradient(0,0,w,0,new int[]{0xd5120804,0xb51a0d06,0x00180b04},new float[]{0,.24f,.39f},Shader.TileMode.CLAMP));
    }
    void update(int next,long deadline,int brooms){
        if(count!=brooms){count=brooms;invalidate();}
        until=deadline;
        if(level==next)return;
        if(level==0)started=SystemClock.elapsedRealtime();
        level=next;invalidate();
    }
    @Override protected void onDraw(Canvas c){
        if(room!=null){
            c.save();c.scale(getWidth()/640f,getHeight()/360f);
            c.drawBitmap(room,0,0,photo);
            for(int i=count;i<3;i++)hideBroom(c,i);
            c.restore();
        }
        c.drawRect(area,shade);
        long now=SystemClock.elapsedRealtime();
        if(now>=until)level=0;
        if(level==0||steam==null)return;
        int duration=steam.duration()>0?steam.duration():4000;
        long elapsed=now-started;
        steam.setTime((int)(elapsed%duration));
        float edge=Math.min(getWidth()*.33f,getHeight()*.67f);
        float a=Math.min(1f,elapsed/550f);
        plume.setAlpha(Math.round((level==2?225:173)*a));
        c.save();c.translate(getWidth()*.795f-edge*.5f,getHeight()*.665f-edge*.93f+8*(1-a));
        c.scale(edge/steam.width(),edge/steam.height());
        steam.draw(c,0,0,plume);
        c.restore();
        postInvalidateDelayed(elapsed<550?40:Math.min(250-elapsed%250,until-now));
    }
}
