package com.projectmanagerpro

/** The details pane wraps short pages and caps tall pages to retain the chat. */
internal object PanelViewport {
 fun contentWidth(screenWidth:Int,preferredWidth:Int,margin:Int):Int =
  minOf(preferredWidth,(screenWidth-margin).coerceAtLeast(1)).coerceAtLeast(1)
 fun detailsHeight(screenHeight:Int):Int=(screenHeight*0.57f).toInt().coerceAtLeast(1)
}
