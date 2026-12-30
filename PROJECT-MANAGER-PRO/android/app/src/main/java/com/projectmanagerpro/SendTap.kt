package com.projectmanagerpro

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Win

internal data class TapBounds(val left:Int,val top:Int,val right:Int,val bottom:Int) {
 val x get()=left+(right-left)/2
 val y get()=top+(bottom-top)/2
 fun covers(px:Int,py:Int)=px in left until right && py in top until bottom
}

internal fun Rect.bounds()=TapBounds(left,top,right,bottom)
internal fun Node.screenBox()=Rect().also{getBoundsInScreen(it)}.bounds()
private fun Win.screenBox()=Rect().also{getBoundsInScreen(it)}.bounds()

internal fun safeCenter(previous:TapBounds?,box:TapBounds,window:TapBounds,blocked:List<TapBounds>,density:Float):Boolean {
 if(previous!=box || box.left<0 || box.top<0 || density<=0)return false
 val w=(box.right-box.left)/density
 val h=(box.bottom-box.top)/density
 if(w !in 12f..180f || h !in 12f..96f)return false
 if(!window.covers(box.left,box.top) || !window.covers(box.right-1,box.bottom-1))return false
 return blocked.none{it.covers(box.x,box.y)}
}

internal fun verifiedCenter(send:Node,input:Node,previous:TapBounds?,windows:List<Win>,
                            panel:TapBounds?,density:Float):TapBounds? {
 val app=windows.singleOrNull{it.id==send.windowId && it.type==Win.TYPE_APPLICATION} ?: return null
 if(!app.isActive || !app.isFocused || app.id!=input.windowId)return null
 if(android.os.Build.VERSION.SDK_INT>=33 && app.displayId!=android.view.Display.DEFAULT_DISPLAY)return null
 if(!send.refresh() || !send.isEnabled || !send.sendButton())return null
 val box=send.screenBox()
 val blocked=windows.filter{it.layer>app.layer}.map{it.screenBox()}+listOfNotNull(panel,input.screenBox())
 return box.takeIf{safeCenter(previous,it,app.screenBox(),blocked,density)}
}
