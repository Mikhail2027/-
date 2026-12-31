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
    private static long lastGood;
    private static boolean lost;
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
        return new Notification.Builder(c,channel).setContentTitle("Сауна • Оповещения").setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(tap).setAutoCancel(channel.equals(ALERT)).setOnlyAlertOnce(channel.equals(LOW))
            .setOngoing(channel.equals(LOW)).build();
    }
    static void event(Context c,int n,String text){
        if(enabled(c))manager(c).notify(n,make(c,ALERT,text));
    }
    static synchronized void reset(){identity="";lastGood=0;lost=false;edges=new AlertEdges();}
    static synchronized void observe(Context c,JSONObject j){
        if(j==null){
            if(lastGood>0&&!lost&&SystemClock.elapsedRealtime()-lastGood>=20000){
                lost=true;event(c,30,"Нет свежих данных от контроллера");
            }
            return;
        }
        String device=j.optString("id");
        if(!device.equals(identity)){reset();identity=device;}
        lastGood=SystemClock.elapsedRealtime();
        if(lost){lost=false;event(c,30,"Связь восстановлена");}
        int flags=(j.optBoolean("test")?1:0)|(j.optBoolean("fault")?2:0)|(j.optBoolean("mcp_fault")?4:0)|(j.optBoolean("session_finished")?8:0);
        int rise=edges.update(flags);
        if((rise&2)!=0)event(c,12,"Авария контроллера. Проверьте стенд.");
        if((rise&4)!=0)event(c,14,"Ошибка расширителя MCP23017");
        if((rise&1)!=0)event(c,11,"Тест связи получен от контроллера");
        if((rise&8)!=0)event(c,18,"Таймер завершил цикл");
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(key!=null)return START_NOT_STICKY;
        channels(this);
        startForeground(90,make(this,LOW,"Наблюдение до 15 минут • проверка Интернета"));
        SharedPreferences prefs=getSharedPreferences("local_pair",MODE_PRIVATE);
        key=prefs.getString("key","");id=prefs.getString("id","");
        if(key.isEmpty()||id.isEmpty()){stopSelf();return START_NOT_STICKY;}
        ui.postDelayed(()->stopSelf(),900000);
        executor.scheduleWithFixedDelay(()->{
            if(done||visible)return;
            JSONObject j=null;
            try{
                RemoteLink.Reply r=link.rpc(key,"status");
                if(r.code==200&&id.equals(r.json.optString("id"))&&r.json.optInt("protocol")==1)j=r.json;
            }catch(Exception ignored){}
            final JSONObject sample=j;
            ui.post(()->{
                if(done||visible||!key.equals(prefs.getString("key","")))return;
                observe(this,sample);
                manager(this).notify(90,make(this,LOW,sample==null?"Нет ответа через Интернет":"Наблюдение • связь через Интернет"));
            });
        },0,2500,TimeUnit.MILLISECONDS);
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int startId,int type){stopSelf();}
    @Override public void onDestroy(){
        done=true;ui.removeCallbacksAndMessages(null);executor.execute(link::close);executor.shutdown();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
