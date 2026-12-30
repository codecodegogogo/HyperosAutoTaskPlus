package com.miui.autotask.taskitem;
public abstract class SwitchTypeItem extends TaskItem {
 private boolean mode;
 public boolean t(){return mode;} public int u(){return mode?0:1;}
 public void v(boolean value){mode=value;} public boolean l(){return true;}
}
