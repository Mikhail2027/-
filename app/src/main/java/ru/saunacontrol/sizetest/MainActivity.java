package ru.saunacontrol.sizetest;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.Camera;
import android.view.SurfaceView;
import android.view.SurfaceHolder;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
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
    private static final int BACK=0xff19100c, PANEL=0xff312119, TEXT=0xfff4f1e8, MUTED=0xffd7bda5, ACCENT=0xffffbd73;
    private LinearLayout root, body;
    private TextView connection, temp, humid, target, heat, device, address, hyst, warning;
    private boolean settings, active, busy;
    private volatile int generation;
    private boolean writing, viaInternet;
    private int boundVersion;
    private boolean remoteInvitation;
    private String invitationRequest="";
    private final RemoteLink remoteLink=new RemoteLink();
    private Button editButton, stopButton;
    private TextView usersText, slotText;
    private String ip="", key="", id="", status="Не привязан";
    private JSONObject sample;
    private SharedPreferences prefs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Runnable tick=new Runnable(){public void run(){if(active){if(!id.isEmpty())Watch.check(MainActivity.this);if(busy)refresh();poll();ui.postDelayed(this,2500);}}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("local_pair",MODE_PRIVATE);
        ip=prefs.getString("ip","");key=prefs.getString("key","");id=prefs.getString("id","");boundVersion=prefs.getInt("version",0);
        if(!privateIp(ip)||!validKey(key)){ip="";key="";id="";}
        Watch.channels(this);if(!ip.isEmpty())status="Подключение...";
        show(false);
    }
    @Override protected void onResume(){super.onResume();if(Watch.until==0&&pausedAt>0&&android.os.SystemClock.elapsedRealtime()-pausedAt>=20000){Watch.reset();sample=null;if(!id.isEmpty())status="Подключение…";}Watch.visible=true;active=true;ui.removeCallbacks(tick);ui.post(tick);}
    private long pausedAt;
    @Override protected void onPause(){pausedAt=android.os.SystemClock.elapsedRealtime();if(steam!=null)steam.update(0,0,0);Watch.visible=false;closeScanner();active=false;ui.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){generation++;active=false;ui.removeCallbacksAndMessages(null);worker.execute(remoteLink::close);worker.shutdown();super.onDestroy();}
    private static boolean privateIp(String ip){
        if(ip==null||!ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        String[] parts=ip.split("\\.");int[] n=new int[4];
        for(int i=0;i<4;i++){n[i]=Integer.parseInt(parts[i]);if(n[i]>255||!parts[i].equals(Integer.toString(n[i])))return false;}
        return n[0]==10||(n[0]==172&&n[1]>=16&&n[1]<=31)||(n[0]==192&&n[1]==168);
    }
    private static boolean validKey(String x){return x!=null&&x.matches("[0-9a-f]{32}");}
    private Camera camera;
    private AlertDialog scanner;
    private long nextFrame;
    private void closeScanner(){
        Camera c=camera;camera=null;
        if(c!=null){try{c.setPreviewCallback(null);c.stopPreview();}catch(RuntimeException ignored){}c.release();}
        AlertDialog d=scanner;scanner=null;if(d!=null)d.dismiss();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==41){
            if(results.length>0&&results[0]==0)checkNotice();
            else noticeSettings();
            return;
        }
        if(code!=20)return;
        if(results.length>0&&results[0]==0)scan();
        else Toast.makeText(this,"Разрешите камеру или вставьте текст второго QR",Toast.LENGTH_LONG).show();
    }
    private void stopWatch(){stopService(new android.content.Intent(this,Watch.class));}
    private void checkNotice(){
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},41);return;
        }
        if(!Watch.enabled(this)){noticeSettings();return;}
        if(testNotice){testNotice=false;Watch.event(this,22,"Проверка звука этого телефона");return;}
        startWatch();
    }
    private void scan(){
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){
            requestPermissions(new String[]{android.Manifest.permission.CAMERA},20);return;
        }
        SurfaceView preview=new SurfaceView(this);
        LinearLayout box=new LinearLayout(this);
        box.addView(preview,new LinearLayout.LayoutParams(-1,Math.min(dp(340),getResources().getDisplayMetrics().heightPixels/2)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Наведите на QR 2 • Вход").setView(box)
            .setNegativeButton("Отмена",null).create();
        scanner=dialog;
        dialog.setOnDismissListener(d->{if(scanner==dialog)closeScanner();});
        preview.getHolder().addCallback(new SurfaceHolder.Callback(){
            public void surfaceChanged(SurfaceHolder h,int f,int w,int height){}
            public void surfaceDestroyed(SurfaceHolder h){if(scanner==dialog)closeScanner();}
            public void surfaceCreated(SurfaceHolder h){
                if(scanner!=dialog)return;
                try{
                    int index=0;
                    Camera.CameraInfo info=new Camera.CameraInfo();
                    for(int i=0;i<Camera.getNumberOfCameras();i++){
                        Camera.getCameraInfo(i,info);if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){index=i;break;}
                    }
                    Camera.getCameraInfo(index,info);
                    camera=Camera.open(index);
                    Camera.Parameters params=camera.getParameters();
                    Camera.Size best=params.getPreviewSize();
                    for(Camera.Size size:params.getSupportedPreviewSizes())
                        if(Math.abs(size.width-800)<Math.abs(best.width-800))best=size;
                    params.setPreviewSize(best.width,best.height);
                    if(params.getSupportedFocusModes().contains("continuous-picture"))params.setFocusMode("continuous-picture");
                    camera.setParameters(params);
                    camera.setDisplayOrientation((info.orientation+360-getWindowManager().getDefaultDisplay().getRotation()*90)%360);
                    camera.setPreviewDisplay(h);
                    camera.setPreviewCallback((data,c)->{
                        long now=android.os.SystemClock.elapsedRealtime();
                        if(c!=camera||now<nextFrame)return;
                        nextFrame=now+240;
                        Camera.Size dim=c.getParameters().getPreviewSize();
                        int w=dim.width,y=dim.height;
                        String value;
                        try{
                            LuminanceSource src=new PlanarYUVLuminanceSource(data,w,y,0,0,w,y,false);
                            value=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(src))).getText();
                        }catch(Exception e){return;}
                        nextFrame=Long.MAX_VALUE;
                        ui.post(()->{if(scanner==dialog){closeScanner();parse(value);}});
                    });
                    nextFrame=0;camera.startPreview();
                }catch(Exception e){ui.post(()->{if(scanner==dialog){closeScanner();Toast.makeText(MainActivity.this,"Камера недоступна",Toast.LENGTH_LONG).show();}});}
            }
        });
        dialog.show();
    }
    private void parse(String value){
        String[] parts=value.trim().split("[|]",-1);
        if(parts.length!=3||!("SAUNA021".equals(parts[0])||"SAUNA22".equals(parts[0])||"SAUNA21".equals(parts[0])||"SAUNA20".equals(parts[0]))||!privateIp(parts[1])||!validKey(parts[2])){
            new AlertDialog.Builder(this).setMessage("Нужен второй QR для входа. На контроллере нажмите «Вход».")
                .setPositiveButton("Повторить",(d,w)->scan()).setNegativeButton("Отмена",null).show();return;
        }
        final boolean mobile="SAUNA021".equals(parts[0]);
        new AlertDialog.Builder(this).setTitle("Привязать контроллер?")
            .setMessage(mobile?"Одноразовый вход через Интернет. Wi-Fi телефона не требуется. Для версии контроллера 0.2.3 каждый телефон получает отдельную привязку.":parts[1]+" • Подключение в доверенной сети Wi-Fi.")
            .setPositiveButton("Привязать",(d,w)->{stopWatch();Watch.reset();prefs.edit().remove("history").apply();generation++;remoteInvitation=mobile;invitationRequest=mobile?RemoteLink.fresh():"";ip=parts[1];key=parts[2];id="";boundVersion=0;sample=null;status="Проверка кода…";refresh();poll();})
            .setNegativeButton("Отмена",null).show();
    }
    private void manual(){
        EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(129);
        new AlertDialog.Builder(this).setTitle("Вставьте текст второго QR").setView(e)
            .setNegativeButton("Отмена",null).setPositiveButton("Далее",(d,w)->parse(e.getText().toString())).show();
    }
    private static Network localNetwork(android.content.Context ctx){
        ConnectivityManager cm=(ConnectivityManager)ctx.getSystemService(CONNECTIVITY_SERVICE);
        if(cm==null)return null;
        Network current=cm.getActiveNetwork();
        NetworkCapabilities cap=current==null?null:cm.getNetworkCapabilities(current);
        if(cap!=null&&(cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)))return current;
        for(Network n:cm.getAllNetworks()){
            cap=cm.getNetworkCapabilities(n);
            if(cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return n;
        }
        return null;
    }
    private static String readResponse(HttpURLConnection c)throws Exception{
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[512];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>4096)throw new java.io.IOException("large");out.write(buf,0,n);}
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    private static HttpURLConnection localConnection(Network net,String host,String path)throws Exception{
        if(net==null)throw new java.io.IOException("Wi-Fi unavailable");
        HttpURLConnection c=(HttpURLConnection)net.openConnection(new URL("http://"+host+path));
        c.setConnectTimeout(1400);c.setReadTimeout(1800);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
        return c;
    }
    private static boolean verifyLocal(Network net,String host,String expected)throws Exception{
        HttpURLConnection c=localConnection(net,host,"/api/identity");
        try{return c.getResponseCode()==200&&expected.equals(readResponse(c));}finally{c.disconnect();}
    }
    private static boolean validStatus(JSONObject j,String expected)throws Exception{
        String other=j.getString("id");return j.getInt("protocol")==1&&other.matches("CYD-[0-9A-F]{12}")&&(expected.isEmpty()||expected.equals(other));
    }
    static JSONObject lan(android.content.Context c,String host,String key,String id){
        HttpURLConnection conn=null;
        try{
            Network net=localNetwork(c);
            if(!privateIp(host)||net==null||!verifyLocal(net,host,id))return null;
            conn=localConnection(net,host,"/api/status");conn.setRequestProperty("X-Sauna-Key",key);
            JSONObject j=new JSONObject(readResponse(conn));
            if(validStatus(j,id))return j;
        }catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
        return null;
    }
    private void poll(){
        if(!active||busy||writing||ip.isEmpty()||!validKey(key))return;
        busy=true;final int g=generation,version=boundVersion;final String host=ip,secret=key,expected=id;
        final boolean pairRemote=expected.isEmpty()&&remoteInvitation;final String pairRid=invitationRequest;
        worker.execute(()->{
            JSONObject result=null;boolean online=false;String error=expected.isEmpty()?(pairRemote?"Ожидание QR 2 • проверьте Интернет контроллера и повторите сканирование при истечении кода":"Для первой привязки подключитесь к Wi-Fi контроллера"):"Нет связи • проверьте ИНТ на контроллере";
            HttpURLConnection c=null;
            Network net=null;try{net=localNetwork(this);}catch(RuntimeException ignored){}
            if(pairRemote)try{
                RemoteLink.Reply reply=remoteLink.rpc("pair:"+secret,"pair",pairRid);
                if(reply.code==200&&validStatus(reply.json,"")&&validKey(reply.json.optString("key"))&&reply.json.optInt("version")>=25){result=reply.json;online=true;}
            }catch(Exception ignored){}
            if(!pairRemote&&net!=null)try{
                if(!expected.isEmpty()&&version>=22&&!verifyLocal(net,host,expected))throw new java.io.IOException("different LAN");
                c=localConnection(net,host,expected.isEmpty()?"/api/pair":"/api/status");
                c.setRequestMethod("GET");c.setRequestProperty("X-Sauna-Key",secret);
                int code=c.getResponseCode();
                if(code==403)error="Код недействителен. Привяжите заново";
                else if(code==200){
                    JSONObject j=new JSONObject(readResponse(c));
                    if(validStatus(j,expected)&&(!expected.isEmpty()||validKey(j.optString("key"))))result=j;
                }
            }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
            if(result==null&&!expected.isEmpty()&&version>=22)try{
                RemoteLink.Reply reply=remoteLink.rpc(secret,"status");
                if(reply.code==200&&validStatus(reply.json,expected)&&reply.json.optInt("version")>=22){
                    result=reply.json;online=true;
                }
            }catch(Exception ignored){}
            if(result!=null&&!online)remoteLink.close();
            final JSONObject r=result;final boolean internet=online;final String failure=error;
            ui.post(()->{
                busy=false;if(g!=generation){if(active)poll();return;}
                if(active&&(!expected.isEmpty()||r!=null))Watch.observe(this,r);sample=r;sampleAt=android.os.SystemClock.elapsedRealtime();viaInternet=internet;status=r==null?failure:internet?"Подключено • Интернет":"Подключено • Wi-Fi / VPN";
                if(r!=null&&(expected.isEmpty()||boundVersion!=r.optInt("version"))){remoteInvitation=false;invitationRequest="";id=r.optString("id");key=r.optString("key",secret);boundVersion=r.optInt("version");prefs.edit().putString("ip",host).putString("key",key).putString("id",id).putInt("version",boundVersion).apply();}
                if(r!=null&&expected.isEmpty())show(false);else refresh();
            });
        });
    }
    private boolean canControl(){return sample!=null&&!id.isEmpty()&&sample.optInt("version")>=21&&sample.optBoolean("outputs_locked");}
    private void sendCommand(String endpoint,String form){
        if(!canControl()||writing)return;
        writing=true;refresh();
        final boolean remote=viaInternet;final int version=boundVersion;
        final int g=generation;final String host=ip,secret=key,expected=id;
        worker.execute(()->{
            String message="Нет ответа. Проверьте состояние контроллера.";
            HttpURLConnection c=null;
            try{
                if(g!=generation)return;
                int code;
                if(remote){
                    RemoteLink.Reply status=remoteLink.rpc(secret,"status");
                    if(status.code!=200||!validStatus(status.json,expected))throw new java.io.IOException("identity");
                    String challenge=status.json.optString("challenge");
                    if(!validKey(challenge))throw new java.io.IOException("challenge");
                    String cmd=endpoint.equals("/api/settings")?"settings":endpoint.equals("/api/aux")?"aux":endpoint.equals("/api/scene")?"scene":endpoint.equals("/api/start")?"start":"stop";
                    String request=cmd+"|"+challenge;
                    if(cmd.equals("aux")||cmd.equals("scene"))request+="|"+form.substring(4);
                    if(cmd.equals("settings")){
                        String[] args=form.split("&");
                        if(args.length!=4)throw new java.io.IOException("settings");
                        for(String arg:args)request+="|"+arg.substring(arg.indexOf('=')+1);
                    }
                    if(g!=generation)return;
                    code=remoteLink.rpc(secret,request).code;
                }else{
                    Network net=localNetwork(this);
                    if(version>=22&&!verifyLocal(net,host,expected))throw new java.io.IOException("identity");
                    c=localConnection(net,host,endpoint);
                    c.setRequestMethod("POST");c.setRequestProperty("X-Sauna-Key",secret);
                    c.setRequestProperty("X-Sauna-Id",expected);
                    c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");
                    c.setDoOutput(true);
                    byte[] data=form.getBytes(StandardCharsets.UTF_8);
                    c.setFixedLengthStreamingMode(data.length);
                    try(java.io.OutputStream out=c.getOutputStream()){out.write(data);}
                    code=c.getResponseCode();
                }
                if(code==200)message=endpoint.equals("/api/settings")?"Настройки сохранены в контроллере":endpoint.equals("/api/aux")?"Команда принята • проверяем состояние":endpoint.equals("/api/start")?"Цикл запущен":endpoint.equals("/api/scene")?"Сценарий сохранён":"Стоп принят";
                else if(code==409&&endpoint.equals("/api/scene"))message="Проверьте назначение, таймер и откройте сценарий заново";
                else if(code==409&&endpoint.equals("/api/start"))message="Пуск запрещён. Проверьте датчик, выходы и аварии";
                else if(code==409&&endpoint.equals("/api/aux"))message="Команда отклонена. Проверьте режим и назначение выходов.";
                else if(code==409)message="Уставка изменилась на контроллере. Откройте настройки снова.";
                else if(code==403)message="Доступ устарел. Привяжите контроллер снова.";
                else if(code==400)message="Недопустимые параметры";
                else if(code==500)message="Контроллер не подтвердил сохранение";
            }catch(Exception ignored){}finally{
                if(c!=null)c.disconnect();
                final String result=message;
                ui.post(()->{writing=false;if(g==generation){sample=null;status="Обновление…";refresh();Toast.makeText(this,result,Toast.LENGTH_LONG).show();}if(active)poll();});
            }
        });
    }
    private void editSettings(){
        if(!canControl())return;
        double baseT=sample.optDouble("target",Double.NaN),baseH=sample.optDouble("hysteresis",Double.NaN);
        if(!Double.isFinite(baseT)||!Double.isFinite(baseH))return;
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(22),dp(10),dp(22),dp(10));
        label(form,"Уставка, °C (30–120)",15,TEXT,true,2);
        EditText t=new EditText(this);t.setInputType(2);t.setSingleLine(true);t.setText(String.format(Locale.US,"%.0f",baseT));form.addView(t);
        label(form,"Гистерезис, °C (0,5–10)",15,TEXT,true,2);
        EditText h=new EditText(this);h.setInputType(8194);h.setSingleLine(true);h.setText(String.format(Locale.US,"%.1f",baseH));form.addView(h);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Температура").setView(form).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                double a=Double.parseDouble(t.getText().toString().trim()),b=Double.parseDouble(h.getText().toString().trim().replace(',','.'));
                if(!Double.isFinite(a)||a<30||a>120||a!=Math.rint(a)){t.setError("30–120, целое число");return;}
                if(!Double.isFinite(b)||b<0.5||b>10||2*b!=Math.rint(2*b)){h.setError("0,5–10, шаг 0,5");return;}
                if(!canControl()||writing){Toast.makeText(this,"Дождитесь связи с контроллером",Toast.LENGTH_SHORT).show();return;}
                sendCommand("/api/settings",String.format(Locale.US,"target=%.0f&hysteresis=%.1f&base_target=%.1f&base_hysteresis=%.1f",a,b,baseT,baseH));
                dialog.dismiss();
            }catch(NumberFormatException e){t.setError("Проверьте числа");}
        }));
        dialog.show();
    }
    private String sensorsReport(){
        if(sample==null||sample.optInt("version")<21)return "Нет свежей диагностики";
        StringBuilder b=new StringBuilder();
        int ts=sample.optInt("temp_source"),hs=sample.optInt("humidity_source");
        b.append("Источник температуры: ").append(ts==1?"DS18B20":ts==2?"DHT22":"нет").append("\n");
        b.append("Источник влажности: ").append(sample.optBoolean("humidity_choice")?"требуется выбор":hs==1?"DHT22":hs==2?"I²C":"нет").append("\n\n");
        b.append("DS18B20: ").append(sample.optInt("ds_count")).append(" • ").append(number("ds_temp","°C")).append("\n");
        b.append("AM2302 / DHT22: ").append(sample.optBoolean("dht_present")?number("dht_temp","°C")+" / "+number("dht_humidity","%"):"не обнаружен").append("\n");
        String[] codes={"sht44","sht45","bme76","bme77"},names={"SHT3x 0x44","SHT3x 0x45","BME280 0x76","BME280 0x77"};
        for(int i=0;i<codes.length;i++)b.append(names[i]).append(": ").append(sample.optBoolean(codes[i]+"_present")?number(codes[i]+"_temp","°C")+" / "+number(codes[i]+"_humidity","%"):"нет").append("\n");
        b.append("MCP23017: ").append(sample.optBoolean("mcp_fault")?"ошибка":sample.optBoolean("mcp_present")?"обнаружен":"не обнаружен");
        return b.toString();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private TextView label(LinearLayout b,String s,int sp,int color,boolean bold,int bottom){TextView t=text(s,sp,color,bold);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(bottom);b.addView(t,lp);return t;}
    private TextView row(LinearLayout box,String left){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);TextView a=text(left,15,MUTED,false),b=text("—",15,TEXT,true);b.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);r.addView(a,new LinearLayout.LayoutParams(0,-2,1));r.addView(b,new LinearLayout.LayoutParams(0,-2,1));r.setMinimumHeight(dp(32));box.addView(r);return b;}
    private SteamView steam;
    private long sampleAt;
    private Button beginCycle;
    private boolean testNotice;
    private void notices(){
        LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),0,dp(18),0);
        label(p,Watch.enabled(this)?"Android разрешает уведомления":"Разрешите уведомления в Android",14,ACCENT,false,4);
        String[] choices={"Пуск цикла","Стоп и конец таймера","Запрос нагрева включён","Запрос нагрева отключён","Связь и перезапуск","Датчики и аварии"};
        for(int i=0;i<choices.length;i++){
            final String k="notice"+i;
            CheckBox b=new CheckBox(this);b.setText(choices[i]);b.setChecked(prefs.getBoolean(k,true));
            b.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(k,on).apply());p.addView(b);
        }
        pair(p,button("Проверить звук",true,v->{testNotice=true;checkNotice();}),button("Android",true,v->noticeSettings()));
        label(p,"Для фоновых событий включите наблюдение на этом телефоне. Срок — 2 часа.",13,MUTED,false,4);
        ScrollView sv=new ScrollView(this);sv.addView(p);
        new AlertDialog.Builder(this).setTitle("На этом телефоне").setView(sv).setNegativeButton("Готово",null)
         .setPositiveButton(Watch.until>0?"Выключить фон":"Включить фон",(d,w)->{testNotice=false;if(Watch.until>0)stopWatch();else checkNotice();}).show();
    }
    private void noticeSettings(){
        android.content.Intent i=new android.content.Intent(Watch.manager(this).areNotificationsEnabled()?android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS:android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        startActivity(i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,"sauna_events"));
    }
    private void sceneList(){
        if(sample==null||sample.optJSONArray("scene")==null){info("Сценарии","Дождитесь связи с прошивкой 0.2.15");return;}
        new AlertDialog.Builder(this).setTitle("Сценарии").setItems(names,(d,i)->sceneEdit(i)).setNegativeButton("Закрыть",null).show();
    }
    private EditText input(LinearLayout box,String title,int value){
        label(box,title,14,MUTED,false,1);EditText e=new EditText(this);e.setInputType(2);e.setSingleLine();e.setText(""+value);box.addView(e);return e;
    }
    private void sceneEdit(int i){
        if(sample==null)return;
        org.json.JSONArray a=sample.optJSONArray("scene");if(a==null||a.length()!=13)return;
        int j=1+4*i;
        LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(20),0,dp(20),0);
        String[] options={"Без сценария • режим выхода","При пуске цикла","При запросе нагрева","При достижении уставки"};
        Spinner trigger=new Spinner(this);trigger.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,options));trigger.setSelection(a.optInt(j));p.addView(trigger);
        int duration=a.optInt(j+2);
        EditText delay=input(p,"Задержка, с",a.optInt(j+1)), minutes=input(p,"Работа, мин",duration/60), seconds=input(p,"Дополнительно, с (0–59)",duration%60),period=input(p,"Интервал пусков, мин (0 — один раз)",a.optInt(j+3));
        label(p,"Общее для всех телефонов. Активный сценарий заменяет режим выхода. Таймер стенда — "+sample.optInt("limit_s")/60+" мин. Сохранение при остановке.",13,ACCENT,false,0);
        ScrollView sv=new ScrollView(this);sv.addView(p);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(names[i]).setView(sv).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
        d.show();d.getButton(-1).setOnClickListener(v->{
            try{
                int t=trigger.getSelectedItemPosition(),z=Integer.parseInt(delay.getText().toString()),m=Integer.parseInt(minutes.getText().toString()),s=Integer.parseInt(seconds.getText().toString()),r=Integer.parseInt(period.getText().toString());
                if(m<0||m>5||s<0||s>59||m*60+s<1||m*60+s>300||z<0||z>299||r<0||r>5||r>0&&m*60+s>=r*60)throw new IllegalArgumentException();
                if(!canControl()||writing||sample.optBoolean("bench_armed")||sample.optInt("bench_mask")!=0){info("Сценарии","Остановите стенд и дождитесь связи");return;}
                if(t>0&&z>=sample.optInt("limit_s")){delay.setError("Задержка должна быть короче цикла");return;}
                sendCommand("/api/scene","set="+a.optLong(0)+","+i+","+t+","+z+","+(m*60+s)+","+r);d.dismiss();
            }catch(Exception e){info("Проверьте время","Работа 1–300 с, задержка 0–299 с, интервал 0–5 мин. При повторении интервал должен быть длиннее работы.");}
        });
    }
    private Button monitor;
    private TextView clock,last;
    private void startWatch(){
        if(id.isEmpty()){Toast.makeText(this,"Сначала привяжите телефон по QR 2",Toast.LENGTH_LONG).show();return;}
        try{startForegroundService(new android.content.Intent(this,Watch.class));}
        catch(RuntimeException e){Toast.makeText(this,"Android не разрешил фоновое наблюдение",Toast.LENGTH_LONG).show();}
        ui.postDelayed(this::refresh,450);
    }
    private Button button(String title,boolean on,View.OnClickListener listener){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setEnabled(on);b.setOnClickListener(listener);
        b.setPadding(dp(8),dp(4),dp(8),dp(4));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{0xffb29b86,TEXT}));
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),bg(title.equals("Стоп")?0xff903f30:0xff503527,14),null));
        return b;
    }
    private LinearLayout card(String title){
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),dp(12),dp(16),dp(12));
        GradientDrawable g=bg(PANEL,19);g.setStroke(dp(1),0xff53392b);box.setBackground(g);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);body.addView(box,lp);
        if(!title.isEmpty())label(box,title,14,ACCENT,true,6);
        return box;
    }
    private void pair(LinearLayout box,View a,View b){
        LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,-2,1);l.rightMargin=dp(8);
        r.addView(a,l);r.addView(b,new LinearLayout.LayoutParams(0,-2,1));box.addView(r);
    }
    private void info(String title,String msg){
        ScrollView scroll=new ScrollView(this);TextView t=text(msg,15,TEXT,false);t.setPadding(dp(22),dp(12),dp(22),dp(12));scroll.addView(t);
        new AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("Закрыть",null).show();
    }
    private void journal(){info("Последние события",prefs.getString("history","Событий пока нет"));}
    private void removePair(){
        new AlertDialog.Builder(this).setTitle("Удалить вход и журнал на телефоне?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{
            stopWatch();Watch.reset();generation++;remoteInvitation=false;invitationRequest="";ip=key=id="";boundVersion=0;sample=null;status="Не привязан";prefs.edit().clear().apply();show(false);
        }).show();
    }
    private AlertDialog outputsDialog;
    private final TextView[] channels=new TextView[3];
    private final Button[] onKeys=new Button[3],offKeys=new Button[3];
    private final String[] names={"Вентилятор","Насос 1","Насос 2"};
    private void aux(int i,boolean on){
        if(!canControl()||sample.optJSONArray("aux_pins")==null)return;
        int pin=sample.optJSONArray("aux_pins").optInt(i,255);
        if(pin>=0&&pin<6)sendCommand("/api/aux","set="+i+pin+(on?1:0));
    }
    private void outputPanel(){
        LinearLayout pane=new LinearLayout(this);pane.setOrientation(1);pane.setPadding(dp(16),dp(8),dp(16),dp(12));
        label(pane,"Только светодиоды. При потере связи выходы останутся включёнными.",14,ACCENT,false,6);
        for(int i=0;i<3;i++){
            final int k=i;
            channels[i]=label(pane,names[i],15,TEXT,true,5);channels[i].setPadding(0,dp(10),0,0);
            onKeys[i]=button("Включить",false,v->aux(k,true));
            offKeys[i]=button("Выключить",false,v->aux(k,false));
            pair(pane,onKeys[i],offKeys[i]);
        }
        ScrollView list=new ScrollView(this);list.addView(pane);
        outputsDialog=new AlertDialog.Builder(this).setTitle("Выходы • MCP23017").setView(list)
            .setNegativeButton("Закрыть",null).setPositiveButton("Стоп всем",null).create();
        outputsDialog.setOnDismissListener(d->outputsDialog=null);
        outputsDialog.show();outputsDialog.getButton(-1).setOnClickListener(v->sendCommand("/api/stop",""));refreshOutputs();
    }
    private void refreshOutputs(){
        if(outputsDialog==null)return;
        boolean ready=canControl()&&!writing;
        outputsDialog.getButton(-1).setEnabled(ready);
        for(int i=0;i<3;i++){
            int pin=sample==null||sample.optJSONArray("aux_pins")==null?255:sample.optJSONArray("aux_pins").optInt(i,255);
            boolean valid=pin>=0&&pin<6;
            boolean set=valid&&(sample.optInt("bench_mask")&(1<<pin))!=0;
            boolean manual=valid&&(sample.optInt("aux_ready")&(1<<i))!=0;
            String state=writing?"Отправка…":sample==null?"Нет данных":!sample.has("aux_pins")?"Нужна 0.2.14":!valid?"Канал недоступен":sample.optBoolean("mcp_fault")?"Ошибка MCP":"GPA"+pin+" • "+(set?"ВКЛ":"ВЫКЛ")+(manual?"":" • Блок.");
            channels[i].setText(names[i]+"  ·  "+state);
            channels[i].setTextColor(set?ACCENT:TEXT);
            onKeys[i].setEnabled(ready&&manual&&!set);
            offKeys[i].setEnabled(ready&&valid&&set&&(sample.optInt("aux_manual")&(1<<i))!=0);
            onKeys[i].setAlpha(onKeys[i].isEnabled()?1f:.45f);offKeys[i].setAlpha(offKeys[i].isEnabled()?1f:.45f);
        }
    }
    private void show(boolean s){
        steam=null;beginCycle=null;settings=s;usersText=slotText=clock=last=temp=humid=target=heat=device=address=hyst=warning=null;editButton=stopButton=monitor=null;
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BACK);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(16)+i.getSystemWindowInsetLeft(),dp(10)+i.getSystemWindowInsetTop(),dp(16)+i.getSystemWindowInsetRight(),dp(10)+i.getSystemWindowInsetBottom());return i;});
        setContentView(root);root.requestApplyInsets();
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.sauna_emblem);logo.setBackground(bg(0xff210b05,13));logo.setClipToOutline(true);
        brand.addView(logo,dp(48),dp(48));
        LinearLayout title=new LinearLayout(this);title.setOrientation(1);title.setPadding(dp(12),0,0,0);
        label(title,s?"Настройки":"Моя сауна",22,TEXT,true,0);
        connection=label(title,status,13,MUTED,false,0);
        brand.addView(title,new LinearLayout.LayoutParams(0,-2,1));brand.addView(text("0.2.15",12,ACCENT,false));
        root.addView(brand);brand.setPadding(0,0,0,dp(12));
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=new LinearLayout(this);body.setOrientation(1);scroll.addView(body);
        if(s){
            LinearLayout c=card("КЛИМАТ");target=row(c,"Уставка");hyst=row(c,"Гистерезис");
            editButton=button("Изменить температуру",false,v->editSettings());c.addView(editButton);
            LinearLayout d=card("КОНТРОЛЛЕР");device=label(d,"",15,TEXT,true,2);address=label(d,"",14,MUTED,false,3);usersText=row(d,"В сети / всего");
            pair(d,button("Сканировать",true,v->scan()),button("Ввести QR 2",true,v->manual()));
            LinearLayout tools=card("СЕРВИС");
            pair(tools,button("Диагностика",true,v->info("Контроллер",health()+"\\n\\n"+sensorsReport()+"\\n\\n"+benchReport())),button("Оповещения",true,v->notices()));
            body.addView(button("Сценарии",true,v->sceneList()));
            if(!id.isEmpty())body.addView(button("Удалить вход",true,v->removePair()));
        }else{
            LinearLayout hero=card("");hero.setBackground(new Timber());
            hero.setPadding(0,0,0,0);hero.setBackground(bg(PANEL,19));hero.setClipToOutline(true);
            FrameLayout scene=new FrameLayout(this);
            hero.addView(scene,new LinearLayout.LayoutParams(-1,-2));
            steam=new SteamView(this);
            scene.addView(steam,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout readings=new LinearLayout(this);readings.setOrientation(1);
            readings.setPadding(dp(15),dp(13),dp(10),dp(11));
            scene.addView(readings,new FrameLayout.LayoutParams(-1,-2));
            label(readings,"ПАРНАЯ",13,ACCENT,true,0);
            temp=label(readings,"",40,TEXT,true,2);temp.setMaxLines(1);
            temp.setTypeface(Typeface.SERIF,Typeface.BOLD);
            temp.setAutoSizeTextTypeUniformWithConfiguration(12,35,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            temp.getLayoutParams().height=dp(50);
            scene.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                int available=Math.max(dp(50),Math.round((r-l)*.315f)-dp(15));
                if(temp!=null&&temp.getLayoutParams().width!=available){temp.getLayoutParams().width=available;temp.requestLayout();}
            });
            temp.setShadowLayer(5,0,2,Color.BLACK);
            target=label(readings,"",14,TEXT,true,1);humid=label(readings,"",14,TEXT,true,0);
            LinearLayout c=card("");clock=text("",16,TEXT,true);heat=text("",14,ACCENT,true);pair(c,clock,heat);
            warning=label(c,"",14,MUTED,false,0);warning.setPadding(0,dp(7),0,0);
            if(id.isEmpty())body.addView(button("Подключить по QR 2",true,v->scan()));
            else{
                LinearLayout outputs=new LinearLayout(this);outputs.setOrientation(1);
                beginCycle=button("Пуск нагрева",false,v->new AlertDialog.Builder(this).setTitle("Запустить стенд?").setMessage("Только светодиоды. Будут запущены активные сценарии.").setPositiveButton("Пуск",(d,w)->sendCommand("/api/start","")).setNegativeButton("Отмена",null).show());
                pair(outputs,beginCycle,button("Выходы",true,v->outputPanel()));
                LinearLayout.LayoutParams outLp=new LinearLayout.LayoutParams(-1,-2);outLp.bottomMargin=dp(9);body.addView(outputs,outLp);
                LinearLayout alerts=card("ОПОВЕЩЕНИЯ");last=label(alerts,"",13,MUTED,false,9);last.setMaxLines(2);last.setEllipsize(android.text.TextUtils.TruncateAt.END);
                monitor=button("Наблюдать 2 ч",true,v->{testNotice=false;if(Watch.until>0){stopWatch();ui.postDelayed(this::refresh,400);}else checkNotice();});
                pair(alerts,monitor,button("Журнал",true,v->journal()));
            }
        }
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(1);nav.setPadding(0,dp(6),0,0);root.addView(nav);
        stopButton=button("Стоп",false,v->sendCommand("/api/stop",""));
        pair(nav,button(s?"Парная":"Настройки",true,v->show(!settings)),stopButton);refresh();
    }
    @Override public void onBackPressed(){if(settings)show(false);else super.onBackPressed();}
    private String number(String name,String unit){if(sample==null||sample.isNull(name))return "— "+unit;double d=sample.optDouble(name,Double.NaN);return Double.isFinite(d)?String.format(Locale.getDefault(),"%.1f %s",d,unit):"— "+unit;}
    private void put(TextView v,String s){if(v!=null)v.setText(s);}
    private String benchReport(){
        if(sample==null||!sample.has("bench_mask"))return "Нет свежих данных";
        boolean fault=sample.optBoolean("mcp_fault"), found=sample.optBoolean("mcp_present");
        long seconds=sample.optLong("remaining_s"), total=sample.optLong("heat_s");
        StringBuilder b=new StringBuilder("Цикл: ").append(sample.optBoolean("bench_armed")?"активен":sample.optBoolean("session_finished")?"завершён":"остановлен");
        b.append("\nОсталось: ").append(String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60));
        b.append("\nЗапрос тепла: ").append(sample.optBoolean("bench_heat")?"да":"нет");
        b.append("\nНаработка запроса: ").append(total/3600).append(" ч ").append(total%3600/60).append(" мин ").append(total%60).append(" с");
        if(fault||!found){b.append("\nMCP: ").append(fault?"ошибка":"не обнаружен").append("\nФизическое состояние неизвестно");if(sample.optBoolean("off_confirmed"))b.append("\nНулевой регистр подтверждён");return b.toString();}
        int mask=sample.optInt("bench_mask",0);
        b.append("\nКоманды GPA0–5: ");
        for(int i=0;i<6;i++)b.append(i==0?"":" / ").append((mask&(1<<i))!=0?"1":"0");
        b.append("\nБез обратной связи по напряжению");
        return b.toString();
    }
    private String health(){
        if(sample==null)return "Нет свежих данных";
        long m=sample.optLong("uptime_s")/60;
        return "Телефон № "+sample.optInt("user_slot")+"   •   Wi-Fi "+sample.optInt("wifi_rssi")+" дБм\nРабота "+m/60+" ч "+m%60+" мин   •   "+sample.optLong("heap_free")/1024+" КБ свободно";
    }
    private void refresh(){
        refreshOutputs();
        boolean ok=sample!=null;
        put(connection,status);connection.setTextColor(ok?0xffa6d6aa:MUTED);
        put(device,id.isEmpty()?"Не привязан":id);put(address,ip);
        put(usersText,ok?sample.optInt("online")+" / "+sample.optInt("users"):"—");
        put(temp,number("temperature","°C"));put(humid,"Влажность "+number("humidity","%"));put(target,(settings?"":"Цель ")+number("target","°C"));put(hyst,number("hysteresis","°C"));
        if(editButton!=null)editButton.setEnabled(canControl()&&!writing);
        stopButton.setEnabled(canControl()&&!writing);
        if(beginCycle!=null)beginCycle.setEnabled(canControl()&&!writing&&sample.optBoolean("start_ok"));
        if(settings)return;
        long secs=ok?sample.optLong("remaining_s"):0;
        put(clock,!ok?"Цикл —":sample.optBoolean("bench_armed")?String.format(Locale.ROOT,"%d:%02d",secs/60,secs%60):sample.optBoolean("session_finished")?"Завершён":"Остановлен");
        put(heat,!ok?"Запрос —":sample.optBoolean("bench_heat")?"Запрос тепла":"Нет запроса");
        boolean bad=ok&&(sample.isNull("ds_temp")||sample.optInt("ds_count")==0);
        boolean mcp=ok&&(sample.optBoolean("mcp_fault")||!sample.optBoolean("mcp_present"));
        boolean fault=ok&&sample.optBoolean("fault");
        int level=SteamState.level(ok&&sample.optBoolean("bench_armed"),ok&&sample.optBoolean("bench_heat"),
            !active||fault||bad||mcp||!ok||sample.isNull("temperature")||sample.optBoolean("session_finished"),
            android.os.SystemClock.elapsedRealtime()-sampleAt,secs);
        int count=ok?SteamState.brooms(sample.optInt("brooms",-1),sample.optDouble("temperature",Double.NaN)):0;
        steam.update(level,sampleAt+Math.min(10000L,secs*1000L),count);
        if(level==1)put(heat,"Пауза нагрева");
        put(warning,!ok?"Нет свежих данных":(fault?"Авария  ·  ":"")+(bad?"DS18B20 — нет данных":"DS18B20 ✓")+(mcp?"  ·  Ошибка MCP":"")+"\nСиловые выходы заблокированы");
        warning.setTextColor(fault||bad||mcp?0xffff967f:MUTED);
        if(monitor!=null){
            long left=Watch.until-android.os.SystemClock.elapsedRealtime();
            monitor.setText(left>0?"Выкл. • "+((left+59999)/60000)+" мин":"Наблюдать 2 ч");
            put(last,!Watch.manager(this).areNotificationsEnabled()?"Уведомления отключены в Android":prefs.getString("history",left>0?"Наблюдение включено":"Для работы в фоне включите наблюдение").split("\n\n")[0]);
        }
    }
}
