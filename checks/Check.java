package ru.saunacontrol.sizetest;
import static ru.saunacontrol.sizetest.AlertEdges.*;
class Check {
 public static void main(String[] args){
  AlertEdges e=new AlertEdges();
  assert e.stale(90000).isEmpty();
  assert e.update(0,90,END).isEmpty();
  assert e.stale(19999).isEmpty();
  assert e.stale(20000).contains("Нет связи");
  assert e.stale(20100).isEmpty();
  String s=e.update(25000,2,DS|TEMP|FAULT|MCP);
  assert s.contains("перезапуск")&&s.contains("восстановлена")&&s.contains("DS18B20")&&s.contains("Авария")&&s.contains("MCP");
  assert e.update(26000,3,DS|TEMP|FAULT|MCP).isEmpty();
  s=e.update(27000,4,0);
  assert s.contains("показания восстановлены")&&s.contains("снята")&&s.contains("MCP");
  assert e.update(28000,5,ARM|HEAT).contains("запущен");
  s=e.update(29000,6,END);
  assert s.contains("Таймер")&&!s.contains("остановлен")&&s.contains("отключён");
  e.update(30000,7,ARM|HUM);
  s=e.update(31000,8,0);
  assert s.contains("влажности")&&s.contains("остановлен");
  assert e.update(32000,9,DS).contains("DS18B20");
  AlertEdges other=new AlertEdges();other.choices=2;other.update(0,0,0);assert other.update(20,1,ARM|HEAT).isEmpty();assert other.update(40,2,0).contains("остановлен");assert other.stale(30000).isEmpty();
  System.out.println("PASS");
 }
}
