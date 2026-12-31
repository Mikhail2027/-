package ru.saunacontrol.sizetest;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class SteamView extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbon=new Path();
    private final float[] center=new float[33];
    private final float[] width=new float[33];
    private final Shader glow=new RadialGradient(50,57,43,0xcfff982f,0x00ff8020,Shader.TileMode.CLAMP);
    private int level;
    private long until;
    SteamView(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void update(int next,long deadline){
        until=deadline;
        if(next!=level){level=next;invalidate();}
    }
    private void stone(Canvas c,float x,float y,float w,float h){
        ink.setColor(level==2?0xffffc177:0xffbc8960);
        c.drawOval(x-w,y-h,x+w,y+h,ink);
        ink.setColor(0xff351c14);
        c.drawOval(x-w+.6f,y-h+1.4f,x+w-.6f,y+h,ink);
        ink.setColor(0xff724633);
        c.drawOval(x-w*.64f,y-h*.4f,x+w*.25f,y,ink);
    }
    @Override protected void onDraw(Canvas c){
        long now=SystemClock.elapsedRealtime();
        if(now>=until)level=0;
        float scale=Math.min(getWidth()/100f,getHeight()/72f);
        c.save();c.translate((getWidth()-100*scale)/2,(getHeight()-72*scale)/2);c.scale(scale,scale);
        if(level!=0){
            float t=(now%120000L)/1000f;
            ink.setShader(glow);ink.setAlpha(level==2?225:75);c.drawRect(0,0,100,72,ink);ink.setShader(null);
            for(int j=-1;j<=1;j++){
                double phase=t*(level==2?3.14:1.57)+j*1.8;
                float height=(level==2?48:32)-Math.abs(j)*7+3*(float)Math.sin(phase*.5);
                for(int k=0;k<=32;k++){
                    float u=k/32f;
                    center[k]=50+j*(14+5*u)+(3+3*u)*(float)Math.sin(8*u-phase)+2*u*(float)Math.cos(12*u+phase);
                    width[k]=(level==2?3.1f:1.9f)*(float)Math.sin(Math.PI*u)*(.95f+.25f*(float)Math.cos(9*u-phase));
                }
                for(int layer=3;layer>=1;layer--){
                    ribbon.rewind();ribbon.moveTo(center[0],54);
                    for(int k=1;k<=32;k++)ribbon.lineTo(center[k]+layer*width[k],54-height*k/32);
                    for(int k=31;k>=0;k--)ribbon.lineTo(center[k]-layer*width[k],54-height*k/32);
                    ribbon.close();ink.setColor(0xfffff5dc);ink.setAlpha(layer==1?(level==2?245:174):30);c.drawPath(ribbon,ink);
                }
            }
            postInvalidateDelayed(40);
        }
        stone(c,50,54,13,7);stone(c,32,59,12,6);stone(c,68,59,12,6);stone(c,49,63,13,6);
        c.restore();
    }
}
