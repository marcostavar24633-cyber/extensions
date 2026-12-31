package com.projectmanagerpro

/** One bounded restoration per genuine detach. An attached window can be hidden
 * by Android; never recreate it because its visibility changed. */
internal class PanelWindowRecovery {
 enum class Action { KEEP, WAIT, REATTACH, STOP }
 private var samples=0
 private var stable=0
 private var attempted=false
 fun observe(attached:Boolean,allowed:Boolean,normalChat:Boolean):Action {
  if(!allowed)return Action.STOP
  if(attached){
   samples=0;stable=0;attempted=false
   return Action.KEEP
  }
  if(++samples>60)return Action.STOP
  if(attempted)return Action.WAIT
  stable=if(normalChat)stable+1 else 0
  if(stable<2)return Action.WAIT
  attempted=true
  return Action.REATTACH
 }
}

/** Read-only fallback: no selection and no input permission is granted by this gate. */
internal object UnboundPanelRecovery {
 fun ordinary(chrome:Boolean,trustedOrigin:Boolean,ordinaryForeground:Boolean,modelMenu:Boolean,
  busy:Boolean,editors:Int,sends:Int,clearComposer:Boolean):Boolean =
  chrome && trustedOrigin && ordinaryForeground && !modelMenu && !busy &&
   editors==1 && sends in 0..1 && clearComposer
}
