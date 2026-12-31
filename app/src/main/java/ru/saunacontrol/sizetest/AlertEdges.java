package ru.saunacontrol.sizetest;
final class AlertEdges {
    static final int TEST=1, FAULT=2, MCP=4, END=8;
    private int previous;
    private boolean first=true;
    int update(int flags) {
        int raised=flags & ~previous;
        if(first)raised &= ~END;
        previous=flags;first=false;
        return raised;
    }
}
