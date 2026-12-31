package ru.saunacontrol.sizetest;
class Check {
 public static void main(String[] args){
  AlertEdges e=new AlertEdges();
  assert e.update(8)==0;
  assert e.update(0)==0;
  assert e.update(1)==1;
  for(int i=0;i<6;i++)assert e.update(1)==0;
  assert e.update(7)==6;
  assert e.update(0)==0;
  assert e.update(8)==8;
  assert e.update(9)==1;
  System.out.println("PASS: test, fault, MCP, timer, deduplication, rearm");
 }
}
