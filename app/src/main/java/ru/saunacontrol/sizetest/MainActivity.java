package ru.saunacontrol.sizetest;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Size-test UI only. It never connects to or operates any equipment. */
public class MainActivity extends Activity {
    private static final int BACK = Color.rgb(17, 22, 27);
    private static final int PANEL = Color.rgb(37, 46, 53);
    private static final int TEXT = Color.rgb(244, 241, 232);
    private static final int MUTED = Color.rgb(181, 190, 191);
    private static final int ACCENT = Color.rgb(232, 179, 110);
    private LinearLayout root, body;
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable background(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    @Override public void onCreate(Bundle state) { super.onCreate(state); show(false); }
    private TextView text(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t;
    }
    private void label(LinearLayout box, String value, int sp, int color, boolean bold, int bottom) {
        TextView t = text(value, sp, color, bold); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(bottom); box.addView(t,lp);
    }
    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18),dp(16),dp(18),dp(16)); c.setBackground(background(PANEL,16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(12); body.addView(c,lp);
        label(c,title,17,TEXT,true,12); return c;
    }
    private Button button(String name, boolean enabled, View.OnClickListener action) {
        Button b = new Button(this); b.setText(name); b.setAllCaps(false); b.setTextSize(15);
        b.setEnabled(enabled); b.setOnClickListener(action); return b;
    }
    private void row(LinearLayout box, String left, String right) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView a=text(left,15,MUTED,false), b=text(right,15,TEXT,true); b.setGravity(Gravity.END);
        row.addView(a,new LinearLayout.LayoutParams(0,dp(38),1)); row.addView(b,new LinearLayout.LayoutParams(0,dp(38),1)); box.addView(row);
    }
    private void show(boolean settings) {
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BACK);
        root.setPadding(dp(20),dp(35),dp(20),dp(16)); setContentView(root);
        label(root,"САУНА",13,ACCENT,true,4); label(root,settings?"Настройки":"Запуск и контроль",26,TEXT,true,8);
        label(root,"Демонстрация · контроллер не подключён",14,MUTED,false,16);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(false); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); scroll.addView(body);
        if(settings) renderSettings(); else renderStatus();
        Button nav=button(settings?"Контроль":"Настройки",true,v->show(!settings)); root.addView(nav,new LinearLayout.LayoutParams(-1,dp(54)));
    }
    private void renderStatus() {
        LinearLayout s=card("Состояние"); row(s,"Подключение","Нет связи"); row(s,"Температура","— °C");
        row(s,"Влажность","— %"); row(s,"Уставка","— °C"); row(s,"Нагрев","Заблокирован");
        LinearLayout controls=card("Управление");
        controls.addView(button("Запустить",false,null),new LinearLayout.LayoutParams(-1,dp(48)));
        controls.addView(button("Остановить",false,null),new LinearLayout.LayoutParams(-1,dp(48)));
        label(controls,"Кнопки недоступны в тестовой версии.",13,MUTED,false,0);
    }
    private void renderSettings() {
        LinearLayout device=card("Контроллер"); row(device,"Идентификатор","Не задан"); row(device,"Адрес","Не подключён");
        device.addView(button("Привязать контроллер",false,null),new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout control=card("Параметры"); row(control,"Температура","— °C"); row(control,"Гистерезис","— °C");
        row(control,"Уведомления","Не подключены");
        label(control,"Настройки и регистрация появятся после подключения сервера контроллера.",13,MUTED,false,0);
    }
}
