package ru.saunacontrol.sizetest;
final class SteamState {
    static int brooms(int reported,double t){
        if(!Double.isFinite(t))return 0;
        if(reported>=0&&reported<=3)return reported;
        return t>=65?3:t>=55?2:t>=45?1:0;
    }
    static int level(boolean armed, boolean heating, boolean unsafe, long age, long left) {
        if (!armed || unsafe || age<0 || age>=10000 || left<=0 || age>=left*1000L) return 0;
        return heating ? 2 : 1;
    }
}
