package com.projectmanagerpro

internal const val TREE_LIMIT=5000

/** Identity comes from AccessibilityNodeInfo.equals (window and source node),
 * never from a label or screen location. Incomplete trees cannot authorize input. */
internal fun <T:Any> uniqueTree(root:T,children:(T)->List<T>?):List<T>? {
 val found=linkedSetOf(root)
 val pending=java.util.ArrayDeque<T>()
 pending.add(root)
 while(pending.isNotEmpty()){
  val next=children(pending.removeFirst()) ?: return null
  for(child in next){
   if(!found.add(child))continue
   if(found.size>TREE_LIMIT)return null
   pending.add(child)
  }
 }
 return found.toList()
}
