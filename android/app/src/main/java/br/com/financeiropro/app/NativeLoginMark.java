package br.com.financeiropro.app;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
final class NativeLoginMark extends View {
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private float progress=1f;
 private ValueAnimator animation;
 NativeLoginMark(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
 @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(ValueAnimator.areAnimatorsEnabled()){progress=0;animation=ValueAnimator.ofFloat(0,1);animation.setDuration(850);animation.setInterpolator(new DecelerateInterpolator());animation.addUpdateListener(a->{progress=(Float)a.getAnimatedValue();invalidate();});animation.start();}}
 @Override protected void onDetachedFromWindow(){if(animation!=null)animation.cancel();super.onDetachedFromWindow();}
 @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/72f;c.save();c.translate((getWidth()-72*scale)/2,(getHeight()-72*scale)/2);c.scale(scale,scale);paint.setColor(Color.rgb(29,78,216));c.drawRoundRect(2,2,70,70,18,18,paint);paint.setColor(Color.WHITE);int[] heights={16,26,37};for(int i=0;i<3;i++){float f=Math.max(0,Math.min(1,(progress-i*.12f)/.76f));float left=16+15*i;c.drawRoundRect(left,55-heights[i]*f,left+10,55,3,3,paint);}c.restore();}
}
