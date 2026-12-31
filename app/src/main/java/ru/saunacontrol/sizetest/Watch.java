package ru.saunacontrol.sizetest;
import android.app.*;
import android.content.*;
import android.os.*;
import org.json.JSONObject;
import java.util.concurrent.*;
public final class Watch extends Service {
    static volatile boolean visible;
    private static final String ALERT="sauna_events", LOW="sauna_watch";
    private static AlertEdges edges=new AlertEdges();
    private static String identity="";
    static volatile long until;
    private String line="";
    private final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    private final RemoteLink link=new RemoteLink();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile boolean done;
    private String key,id;
    static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
    static void channels(Context c){
        manager(c).createNotificationChannel(new NotificationChannel(ALERT,"События сауны",NotificationManager.IMPORTANCE_HIGH));
        manager(c).createNotificationChannel(new NotificationChannel(LOW,"Наблюдение",NotificationManager.IMPORTANCE_LOW));
    }
    static boolean enabled(Context c){
        channels(c);
        return manager(c).areNotificationsEnabled() && manager(c).getNotificationChannel(ALERT).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static Notification make(Context c,String channel,String text){
        PendingIntent tap=PendingIntent.getActivity(c,1,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(c,channel).setContentTitle("Сауна • Сценарии").setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(tap).setAutoCancel(channel.equals(ALERT)).setOnlyAlertOnce(channel.equals(LOW))
            .setOngoing(channel.equals(LOW)).build();
    }
    static void event(Context c,int n,String text){
        if(enabled(c))manager(c).notify(n,make(c,ALERT,text));
    }

    static void log(Context c,String msg){
        if(msg.isEmpty())return;
        SharedPreferences p=c.getSharedPreferences("local_pair",0);
        String stamp=new java.text.SimpleDateFormat("dd.MM  HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date());
        String h=stamp+"   "+msg.replace("\n"," · ")+"\n\n"+p.getString("history","");
        int n=0,i=0;
        while(n<30&&(i=h.indexOf("\n\n",i))>=0){i+=2;n++;}
        p.edit().putString("history",n==30?h.substring(0,i):h).apply();
        event(c,100+(p.getInt("seq",0)%30),msg);
        p.edit().putInt("seq",(p.getInt("seq",0)+1)%30).apply();
    }
    static synchronized void reset(){identity="";edges=new AlertEdges();}
    static void choices(Context c){
        SharedPreferences p=c.getSharedPreferences("local_pair",0);int m=0;
        for(int i=0;i<6;i++)if(p.getBoolean("notice"+i,true))m|=1<<i;
        edges.choices=m;
    }
    static synchronized void check(Context c){choices(c);log(c,edges.stale(SystemClock.elapsedRealtime()));}
    static synchronized void observe(Context c,JSONObject j){
        if(j==null){check(c);return;}
        String device=j.optString("id");
        if(!device.equals(identity)){reset();identity=device;}
        choices(c);int f=0;
        if(j.has("ds_count")&&(j.optInt("ds_count")==0||j.isNull("ds_temp")))f|=AlertEdges.DS;
        if(j.isNull("temperature"))f|=AlertEdges.TEMP;
        if(!j.isNull("humidity"))f|=AlertEdges.HUM;
        if(j.optBoolean("mcp_fault")||!j.optBoolean("mcp_present",true))f|=AlertEdges.MCP;
        if(j.optBoolean("fault"))f|=AlertEdges.FAULT;
        if(j.optBoolean("bench_armed"))f|=AlertEdges.ARM;
        if(j.optBoolean("bench_heat"))f|=AlertEdges.HEAT;
        if(j.optBoolean("session_finished"))f|=AlertEdges.END;
        log(c,edges.update(SystemClock.elapsedRealtime(),j.optLong("uptime_s",-1),f));
    }
    private final Runnable clock=new Runnable(){public void run(){
        if(done)return;
        if(SystemClock.elapsedRealtime()>=until){log(Watch.this,"Два часа наблюдения завершены");stopSelf();return;}
        check(Watch.this);ui.postDelayed(this,2000);
    }};
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(key!=null)return START_NOT_STICKY;
        channels(this);
        startForeground(90,make(this,LOW,"Наблюдение • 2 часа"));
        SharedPreferences prefs=getSharedPreferences("local_pair",MODE_PRIVATE);
        key=prefs.getString("key","");id=prefs.getString("id","");
        if(key.isEmpty()||id.isEmpty()){stopSelf();return START_NOT_STICKY;}
        until=SystemClock.elapsedRealtime()+7200000;ui.post(clock);
        executor.scheduleWithFixedDelay(()->{
            if(done||visible)return;
            JSONObject j=MainActivity.lan(this,prefs.getString("ip",""),key,id);
            boolean local=j!=null;
            if(local)link.close();else
            try{
                RemoteLink.Reply r=link.rpc(key,"status");
                if(r.code==200&&id.equals(r.json.optString("id"))&&r.json.optInt("protocol")==1)j=r.json;
            }catch(Exception ignored){}
            final JSONObject sample=j;
            ui.post(()->{
                if(done||visible||!key.equals(prefs.getString("key","")))return;
                observe(this,sample);
                String msg=sample==null?"Ожидание ответа":local?"Наблюдение • Wi-Fi / VPN":"Наблюдение • Интернет";
                if(!line.equals(msg)){line=msg;manager(this).notify(90,make(this,LOW,msg));}
            });
        },0,2500,TimeUnit.MILLISECONDS);
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId,int type){stopSelf();}
    @Override public void onDestroy(){
        until=0;done=true;ui.removeCallbacksAndMessages(null);executor.execute(link::close);executor.shutdown();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
