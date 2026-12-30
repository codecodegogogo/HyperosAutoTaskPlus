package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;
import com.miui.autotask.taskitem.MuteConditionItem;
import com.google.gson.Gson;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat;
import java.util.ArrayList;
import java.util.List;
public final class MuteStateTest {
 public static void main(String[] args){
  for(boolean silent:new boolean[]{true,false}){
   MuteStateConditionItem trigger=new MuteStateConditionItem();
   ModelCompat.switchValue(trigger,silent); ModelCompat.uuid(trigger,"derived");
   MuteStateConditionItem exit=(MuteStateConditionItem)MuteStateRuntime.opposite(trigger);
   check(ModelCompat.switchValue(exit)==silent,"keep same mode");
   check(exit.isClosed() && exit.j().equals(trigger.j()),"close with same uuid");
   MuteConditionItem.silentNow=silent; MuteConditionItem.dndNow=!silent;
   check(MuteStateRuntime.matches(silent,false,silent?0:2,silent?0:1) && !MuteStateRuntime.matches(silent,true,silent?0:2,silent?0:1),"enabled triggers and does not exit");
   MuteConditionItem.silentNow=!silent; MuteConditionItem.dndNow=silent;
   check(!MuteStateRuntime.matches(silent,false,silent?2:0,silent?1:0) && MuteStateRuntime.matches(silent,true,silent?2:0,silent?1:0),"leaving original mode exits even in other mode");
   MuteConditionItem.silentNow=false; MuteConditionItem.dndNow=false;
   check(!MuteStateRuntime.matches(silent,false,2,0) && MuteStateRuntime.matches(silent,true,2,0),"normal audio closes selected mode");
   MuteStateConditionItem restored=new Gson().fromJson(new Gson().toJson(exit),MuteStateConditionItem.class);
   check(restored.isClosed() && ModelCompat.switchValue(restored)==silent,"save close and mode");
   MuteStateConditionItem back=(MuteStateConditionItem)MuteStateRuntime.opposite(exit);
   check(!back.isClosed() && ModelCompat.switchValue(back)==silent,"opposite is involutive");
   List<Object> exits=new ArrayList<>(); exits.add(exit);
   ModelCompat.switchValue(trigger,!silent);
   check(MuteStateRuntime.syncOpposite(trigger,exits)==0,"sync existing exit");
   check(ModelCompat.switchValue(exit)==!silent && exit.isClosed(),"sync mode with close");
   MuteConditionItem legacy=new MuteConditionItem(); ModelCompat.uuid(legacy,"derived"); legacy.code=4;
   exits.set(0,legacy); MuteStateRuntime.syncOpposite(trigger,exits);
   check(exits.get(0) instanceof MuteStateConditionItem && ((MuteStateConditionItem)exits.get(0)).isClosed(),"replace legacy exit");
   check(((MuteStateConditionItem)exits.get(0)).code==4,"preserve exit selection");
  }
  MuteStateConditionItem legacySource=new MuteStateConditionItem();
  ModelCompat.switchValue(legacySource,true); ModelCompat.uuid(legacySource,"legacy-auto");
  MuteConditionItem legacyExit=new MuteConditionItem();
  ModelCompat.switchValue(legacyExit,false); ModelCompat.uuid(legacyExit,"legacy-auto"); legacyExit.code=4;
  List<Object> sources=new ArrayList<>(); sources.add(legacySource);
  List<Object> oldExits=new ArrayList<>(); oldExits.add(legacyExit);
  check(MuteStateRuntime.reconcile(sources,oldExits)==1,"migrate derived old opposite-mode exit");
  MuteStateConditionItem migrated=(MuteStateConditionItem)oldExits.get(0);
  check(migrated.isClosed() && ModelCompat.switchValue(migrated) && migrated.code==4,"migrate closes same mode and keeps enabled");
  check(MuteStateRuntime.reconcile(sources,oldExits)==0,"migration idempotent");
  MuteStateConditionItem deletedSource=new MuteStateConditionItem();
  ModelCompat.uuid(deletedSource,"deleted"); sources.set(0,deletedSource); oldExits.clear();
  check(MuteStateRuntime.reconcile(sources,oldExits)==0 && oldExits.isEmpty(),"do not recreate deleted exit");
  MuteStateConditionItem manualSource=new MuteStateConditionItem();
  ModelCompat.uuid(manualSource,"source"); sources.set(0,manualSource);
  MuteConditionItem manualExit=new MuteConditionItem(); ModelCompat.uuid(manualExit,"independent"); oldExits.add(manualExit);
  check(MuteStateRuntime.reconcile(sources,oldExits)==0 && oldExits.get(0)==manualExit,"keep independent manual exit");
  for(int zen=1;zen<=3;zen++){
   check(MuteStateRuntime.matches(false,false,2,zen),"DND uses zen state even with normal ringer");
   check(!MuteStateRuntime.matches(false,true,2,zen),"DND close does not match while enabled");
  }
  check(!MuteStateRuntime.matches(false,false,2,-1) && !MuteStateRuntime.matches(false,true,2,-1),"unknown DND state does not trigger");
  System.out.println("MuteStateTest: OK");
 }
 private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
