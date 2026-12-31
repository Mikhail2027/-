package ru.saunacontrol.sizetest;
import android.graphics.*;
import android.graphics.drawable.Drawable;
final class Timber extends Drawable{
 final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 public void draw(Canvas c){
   Rect r=getBounds();float w=r.width(),h=r.height();if(w==0||h==0)return;
   c.save();c.scale(w/340,h/150);Path cut=new Path();cut.addRoundRect(new RectF(0,0,340,150),19,19,Path.Direction.CW);c.clipPath(cut);
   p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,340,90,0xff3a2015,0xff96532b,Shader.TileMode.CLAMP));c.drawRect(0,0,340,150,p);
   p.setShader(null);p.setStyle(Paint.Style.STROKE);c.rotate(-23,295,46);
   for(int i=1;i<76;i++){
     Path a=new Path();float radius=i*4.5f;
     for(int j=0;j<=144;j++){
       double t=j*Math.PI/72, v=radius*(1+0.042*Math.sin(5*t+i*.14)+.019*Math.cos(9*t))+.9*Math.sin(13*t+i);
       float x=(float)(295+v*Math.cos(t)), y=(float)(46+.68*v*Math.sin(t));
       if(j==0)a.moveTo(x,y);else a.lineTo(x,y);
     }
     p.setStrokeWidth(i%4==0?2.3f:1);p.setColor(i%3==0?0x23ffcf82:0x3c280e06);c.drawPath(a,p);
   }
   c.restore();
 }
 public void setAlpha(int a){} public void setColorFilter(ColorFilter f){} public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
