package com.projectmanagerpro

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.*

/** Project Manager Pro palette from styles.css. */
internal object ProTheme {
 const val bg=0xff101116.toInt()
 const val panel=0xff191b23.toInt()
 const val raised=0xff20232d.toInt()
 const val line=0xff363947.toInt()
 const val text=0xfff3f1f6.toInt()
 const val muted=0xffb3b6c6.toInt()
 const val accent=0xffc5a4ff.toInt()
 const val ink=0xff1b1425.toInt()
 const val green=0xff70d6a2.toInt()
 const val red=0xffe78d91.toInt()
 const val amber=0xffe8bd72.toInt()
 fun box(color:Int,radius:Int,border:Int?=null)=GradientDrawable().apply{
  setColor(color);cornerRadius=radius.toFloat()
  if(border!=null)setStroke((radius/10).coerceAtLeast(1),border)
 }
 fun ripple(color:Int,radius:Int)=RippleDrawable(ColorStateList.valueOf(0x33c5a4ff),
  box(color,radius,if(color==raised)line else null),box(-1,radius))
 fun mark(view:TextView){
  val d=view.resources.displayMetrics.density
  view.apply{
   this.text="PM";gravity=Gravity.CENTER;textSize=13f;setTextColor(ink);typeface=Typeface.DEFAULT_BOLD
   background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xffd5b7ff.toInt(),0xff9876db.toInt())).apply{cornerRadius=11*d}
  }
 }
 fun header(parent:LinearLayout,title:String){
  val ctx=parent.context
  fun dp(n:Int)=(n*ctx.resources.displayMetrics.density).toInt()
  parent.addView(LinearLayout(ctx).apply{
   gravity=Gravity.CENTER_VERTICAL;setPadding(0,0,0,dp(16))
   addView(TextView(ctx).also(::mark),dp(40),dp(40))
   addView(LinearLayout(ctx).apply{
    orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,0,0)
    addView(TextView(ctx).apply{this.text="PROJECT MANAGER PRO";textSize=11f;letterSpacing=0.09f;setTextColor(accent);typeface=Typeface.DEFAULT_BOLD})
    addView(TextView(ctx).apply{this.text=title;textSize=21f;setTextColor(ProTheme.text);typeface=Typeface.DEFAULT_BOLD})
   })
  },-1,-2)
 }
 fun button(view:Button,primary:Boolean=false){
  val d=view.resources.displayMetrics.density
  view.apply{
   backgroundTintList=null;isAllCaps=false;textSize=15f;stateListAnimator=null
   background=ripple(if(primary)accent else raised,(12*d).toInt())
   setTextColor(if(primary)ink else ProTheme.text)
   typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
   setPadding((12*d).toInt(),(10*d).toInt(),(12*d).toInt(),(10*d).toInt())
   layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=(8*d).toInt()}
  }
 }
 fun tint(view:CompoundButton){
  val checked=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,muted))
  view.setTextColor(text)
  if(view is Switch){
   view.thumbTintList=checked
   view.trackTintList=ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(0xff71529e.toInt(),line))
  }else view.buttonTintList=checked
 }
}
