package ru.saunacontrol.sizetest;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int BACK=0xff11161b, PANEL=0xff252e35, TEXT=0xfff4f1e8, MUTED=0xffb5bebf, ACCENT=0xffe8b36e;
    private LinearLayout root, body;
    private TextView connection, temp, humid, target, heat, device, address, hyst, warning;
    private boolean settings, active, busy;
    private int generation;
    private String ip="", key="", id="", status="Не привязан";
    private JSONObject sample;
    private SharedPreferences prefs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Runnable tick=new Runnable(){public void run(){if(active){poll();ui.postDelayed(this,2500);}}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("local_pair",MODE_PRIVATE);
        ip=prefs.getString("ip","");key=prefs.getString("key","");id=prefs.getString("id","");
        if(!privateIp(ip)||!validKey(key)){ip="";key="";id="";}
        if(!ip.isEmpty())status="Подключение...";
        show(false);handleLink(getIntent());
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleLink(i);}
    @Override protected void onResume(){super.onResume();active=true;ui.removeCallbacks(tick);ui.post(tick);}
    @Override protected void onPause(){active=false;ui.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){generation++;active=false;ui.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy();}
    private static boolean privateIp(String ip){
        if(ip==null||!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        String[] parts=ip.split("\\.");int[] n=new int[4];
        for(int i=0;i<4;i++){n[i]=Integer.parseInt(parts[i]);if(n[i]>255||!parts[i].equals(Integer.toString(n[i])))return false;}
        return n[0]==10||(n[0]==172&&n[1]>=16&&n[1]<=31)||(n[0]==192&&n[1]==168);
    }
    private static boolean validKey(String x){return x!=null&&x.matches("[0-9a-f]{32}");}
    private void handleLink(Intent i){
        if(i==null||!Intent.ACTION_VIEW.equals(i.getAction())||i.getData()==null)return;
        Uri u=i.getData();
        if("saunatest".equals(u.getScheme())&&"pair".equals(u.getHost())){
            offer(u.getQueryParameter("ip"),u.getQueryParameter("key"));
        }
    }
    private void offer(String host,String token){
        if(!privateIp(host)||!validKey(token)){new AlertDialog.Builder(this).setMessage("Неверная ссылка контроллера. Отсканируйте QR заново.").setPositiveButton("ОК",null).show();return;}
        new AlertDialog.Builder(this).setTitle("Привязка контроллера").setMessage("Адрес: "+host+"\nТолько домашняя Wi-Fi сеть. Тест без шифрования, только чтение показаний.")
            .setNegativeButton("Отмена",null).setPositiveButton("Привязать",(d,w)->{
                generation++;ip=host;key=token;id="";sample=null;status="Проверка контроллера...";
                prefs.edit().clear().apply();refresh();poll();
            }).show();
    }
    private void manual(){
        EditText e=new EditText(this);e.setSingleLine(true);e.setHint("http://.../p/...");
        new AlertDialog.Builder(this).setTitle("Вставьте ссылку из QR").setView(e)
            .setNegativeButton("Отмена",null).setPositiveButton("Далее",(d,w)->{
                Uri u=Uri.parse(e.getText().toString().trim());
                if("http".equals(u.getScheme())&&u.getPort()==-1&&u.getUserInfo()==null&&u.getPathSegments().size()==2&&"p".equals(u.getPathSegments().get(0)))
                    offer(u.getHost(),u.getPathSegments().get(1));
                else if("saunatest".equals(u.getScheme())&&"pair".equals(u.getHost()))offer(u.getQueryParameter("ip"),u.getQueryParameter("key"));
                else offer(null,null);
            }).show();
    }
    private void poll(){
        if(!active||busy||ip.isEmpty()||!validKey(key))return;
        busy=true;final int g=generation;final String host=ip,secret=key,expected=id;
        worker.execute(()->{
            JSONObject result=null;String error="Нет связи с контроллером";
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL("http://"+host+"/api/status").openConnection();
                c.setConnectTimeout(2500);c.setReadTimeout(2500);c.setInstanceFollowRedirects(false);
                c.setRequestMethod("GET");c.setRequestProperty("X-Sauna-Key",secret);c.setUseCaches(false);
                int code=c.getResponseCode();
                if(code==403)error="Код недействителен. Привяжите заново";
                else if(code==200){
                    try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] buf=new byte[512];int n;
                        while((n=in.read(buf))!=-1){if(out.size()+n>4096)throw new Exception("too large");out.write(buf,0,n);}
                        JSONObject j=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                        String remote=j.getString("id");
                        if(j.getInt("protocol")!=1||!remote.matches("CYD-[0-9A-F]{12}"))throw new Exception("bad identity");
                        if(!expected.isEmpty()&&!expected.equals(remote))error="Другой контроллер. Привяжите заново";
                        else result=j;
                    }
                }
            }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
            final JSONObject r=result;final String failure=error;
            ui.post(()->{
                busy=false;if(g!=generation){if(active)poll();return;}
                sample=r;status=r==null?failure:"Подключено • только чтение";
                if(r!=null){id=r.optString("id");prefs.edit().putString("ip",host).putString("key",secret).putString("id",id).apply();}
                refresh();
            });
        });
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private TextView label(LinearLayout b,String s,int sp,int color,boolean bold,int bottom){TextView t=text(s,sp,color,bold);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(bottom);b.addView(t,lp);return t;}
    private LinearLayout card(String title){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(18),dp(16),dp(18),dp(16));c.setBackground(bg(PANEL,16));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);body.addView(c,lp);label(c,title,17,TEXT,true,12);return c;}
    private Button button(String s,boolean enabled,View.OnClickListener l){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setEnabled(enabled);b.setOnClickListener(l);return b;}
    private TextView row(LinearLayout box,String left){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);TextView a=text(left,15,MUTED,false),b=text("—",15,TEXT,true);b.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);r.addView(a,new LinearLayout.LayoutParams(0,-2,1));r.addView(b,new LinearLayout.LayoutParams(0,-2,1));r.setMinimumHeight(dp(42));box.addView(r);return b;}
    private void show(boolean s){
        settings=s;temp=humid=target=heat=device=address=hyst=warning=null;
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BACK);root.setPadding(dp(20),dp(35),dp(20),dp(16));setContentView(root);
        label(root,"САУНА  /  RC16",13,ACCENT,true,4);label(root,s?"Настройки":"Запуск и контроль",26,TEXT,true,8);
        connection=label(root,status,14,MUTED,false,16);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=new LinearLayout(this);body.setOrientation(1);scroll.addView(body);
        if(s){
            LinearLayout d=card("Контроллер");device=row(d,"Идентификатор");address=row(d,"Адрес");
            d.addView(button("Привязать по ссылке",true,v->manual()));
            d.addView(button("Удалить привязку",true,v->{generation++;ip=key=id="";sample=null;status="Не привязан";prefs.edit().clear().apply();refresh();}));
            LinearLayout c=card("Параметры контроллера");target=row(c,"Уставка");hyst=row(c,"Гистерезис");label(c,"Настройки меняются только на экране контроллера.",13,MUTED,false,0);
        }else{
            LinearLayout c=card("Состояние");temp=row(c,"Температура");humid=row(c,"Влажность");target=row(c,"Уставка");heat=row(c,"Нагрев");warning=label(c,"",13,MUTED,false,0);
            LinearLayout control=card("Управление");control.addView(button("Запустить",false,null));control.addView(button("Остановить",false,null));label(control,"Силовые выходы заблокированы",13,MUTED,false,0);
        }
        root.addView(button(s?"Контроль":"Настройки",true,v->show(!settings)),new LinearLayout.LayoutParams(-1,dp(54)));refresh();
    }
    private String number(String name,String unit){if(sample==null||sample.isNull(name))return "— "+unit;double d=sample.optDouble(name,Double.NaN);return Double.isFinite(d)?String.format(Locale.getDefault(),"%.1f %s",d,unit):"— "+unit;}
    private void put(TextView v,String s){if(v!=null)v.setText(s);}
    private void refresh(){
        put(connection,status);put(temp,number("temperature","°C"));put(humid,number("humidity","%"));put(target,number("target","°C"));put(hyst,number("hysteresis","°C"));
        put(heat,"Заблокирован");put(device,id.isEmpty()?"Не задан":id);put(address,ip.isEmpty()?"Не подключён":ip);
        put(warning,sample==null?"Нет свежих данных":sample.optBoolean("fault")?"Авария контроллера":sample.isNull("temperature")?"Датчик температуры не найден / нет данных":"Показания обновляются");
    }
}
