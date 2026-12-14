package com.projectmanagerpro
import org.junit.Test

class NodeWalkTest {
 private data class Item(val id:Int,val label:String)
 @Test fun sameLabelIsNotIdentity(){
  val root=Item(1,"root")
  val a=Item(2,"editor")
  val b=Item(3,"editor")
  check(uniqueTree(root){if(it==root)listOf(a,a.copy(),b) else listOf(root)}==listOf(root,a,b))
 }
 @Test fun longConversationAndIncompleteTrees(){
  fun chain(size:Int)=uniqueTree(1){if(it<size)listOf(it+1) else emptyList()}
  check(chain(2000)?.last()==2000)
  check(chain(TREE_LIMIT)?.size==TREE_LIMIT)
  check(chain(TREE_LIMIT+1)==null)
  check(uniqueTree(1){if(it==1)listOf(2) else null}==null)
 }
}
