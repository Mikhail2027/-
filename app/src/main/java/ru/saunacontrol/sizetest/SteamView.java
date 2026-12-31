package ru.saunacontrol.sizetest;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.*;

@SuppressWarnings("deprecation")
final class SteamView extends View {
    private final Movie steam;
    private final Bitmap room;
    private final Paint photo=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint plume=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shade=new Paint();
    private final Rect area=new Rect();
    private int level,count;
    private static final int[] left={429,308,190},right={533,406,283};
    private final Rect from=new Rect(),to=new Rect();
    // Mirror neighbouring boards to fill the three wall areas without a second photo.
    private void hideBroom(Canvas c,int slot){
        if(slot==2){from.set(284,0,307,47);to.set(216,0,261,47);c.drawBitmap(room,from,to,photo);}
        int x=left[slot],end=right[slot];
        int source=slot==0?537:284,span=slot==0?31:23;
        for(int j=0;x<end;j++){
            int size=Math.min(end-x,span);
            int top=slot==2?47:0;from.set(source,top,source+size,169);to.set(x,top,x+size,169);
            c.save();if((j&1)==1)c.scale(-1,1,x+size*.5f,0);
            c.drawBitmap(room,from,to,photo);c.restore();x+=size;
        }
    }
    private long until,started;
    SteamView(Context c){
        super(c);
        try(InputStream gif=c.getAssets().open("steam.gif");InputStream image=c.getAssets().open("room.webp")){
            steam=Movie.decodeStream(new BufferedInputStream(gif));
            room=BitmapFactory.decodeStream(image);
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
