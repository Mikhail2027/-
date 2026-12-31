package ru.saunacontrol.sizetest;
import java.util.*;
final class AlertEdges {
 int choices=63;
 private boolean seen,lost;
 private long good,uptime;
 private int prev;
 static final int DS=1,MCP=2,FAULT=4,ARM=8,END=16,TEMP=32,HUM=64,HEAT=128;
 String stale(long now){
   if(!seen||lost||now-good<20000)return "";
   lost=true;return (choices&16)==0?"":"Нет связи с контроллером более 20 с. Проверьте сеть и питание.";
 }
 String update(long now,long up,int f){
   List<String> a=new ArrayList<>();
   if(lost&&(choices&16)!=0)a.add("Связь восстановлена");
   boolean reboot=seen&&up>=0&&uptime>=0&&up<uptime;
   if(reboot&&(choices&16)!=0)a.add("Обнаружен перезапуск контроллера");
   int rise=f&~prev,fall=prev&~f;
   if((choices&32)!=0){
   if((rise&DS)!=0)a.add("DS18B20 • нет показаний");
   if((fall&DS)!=0)a.add("DS18B20 • показания восстановлены");
   if((rise&TEMP)!=0&&(f&DS)==0)a.add("Нет данных температуры");
   if((fall&TEMP)!=0&&(fall&DS)==0)a.add("Температура снова доступна");
   if((rise&MCP)!=0)a.add("MCP23017 • нет ответа или ошибка");
   if((fall&MCP)!=0)a.add("MCP23017 • связь восстановлена");
   if((rise&FAULT)!=0)a.add("Авария контроллера");
   if((fall&FAULT)!=0)a.add("Авария снята");
   }
   if(seen){
     if((choices&32)!=0){
     if((fall&HUM)!=0)a.add("Нет данных влажности");
     if((rise&HUM)!=0)a.add("Появились данные влажности");
     }
     if((rise&ARM)!=0&&(choices&1)!=0)a.add("Цикл запущен");
     if((choices&2)!=0&&(rise&END)!=0)a.add("Таймер завершил цикл");
     else if((choices&2)!=0&&(fall&ARM)!=0)a.add("Цикл остановлен");
     if((choices&4)!=0&&(rise&HEAT)!=0)a.add("Запрос нагрева включён");
     if((choices&8)!=0&&(fall&HEAT)!=0)a.add("Запрос нагрева отключён");
   }
   seen=true;lost=false;prev=f;good=now;uptime=up;
   return String.join("\n",a);
 }
}
