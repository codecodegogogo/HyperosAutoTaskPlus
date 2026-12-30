package com.miui.autotask.taskitem;
public class MuteConditionItem extends SwitchTypeItem {
 public static boolean silentNow, dndNow;
 public String e(){return "key_mute_condition_item";} public String h(){return "Mute";}
 public String g(){return t()?"Silent on":"DND on";}
 public int b(){return 1;} public int c(){return 1;} public int i(){return 1;}
 public boolean m(){return t()?silentNow:dndNow;}
}
