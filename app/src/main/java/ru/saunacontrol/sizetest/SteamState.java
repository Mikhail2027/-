package ru.saunacontrol.sizetest;
final class SteamState {
    static int level(boolean armed, boolean heating, boolean unsafe, long age, long left) {
        if (!armed || unsafe || age<0 || age>=10000 || left<=0 || age>=left*1000L) return 0;
        return heating ? 2 : 1;
    }
}
