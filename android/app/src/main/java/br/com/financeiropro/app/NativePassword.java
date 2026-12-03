package br.com.financeiropro.app;
import android.text.GetChars;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import java.util.Arrays;
final class NativePassword extends PasswordTransformationMethod {
 @Override public CharSequence getTransformation(CharSequence source,View view){return new Masked(source);}
 private static final class Masked implements CharSequence,GetChars {
  private final CharSequence source;
  Masked(CharSequence s){source=s;}
  public int length(){return source.length();}
  public char charAt(int i){if(i<0||i>=length())throw new IndexOutOfBoundsException();return '\u2022';}
  public CharSequence subSequence(int start,int end){if(start<0||end<start||end>length())throw new IndexOutOfBoundsException();char[] a=new char[end-start];Arrays.fill(a,'\u2022');return new String(a);}
  public void getChars(int start,int end,char[] dest,int off){if(start<0||end<start||end>length())throw new IndexOutOfBoundsException();Arrays.fill(dest,off,off+end-start,'\u2022');}
  public String toString(){return subSequence(0,length()).toString();}
 }
}
