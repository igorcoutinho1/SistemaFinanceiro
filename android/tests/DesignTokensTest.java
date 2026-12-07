package br.com.financeiropro.app;
public class DesignTokensTest {
    static double linear(double v){return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);}
    static double lum(int c){return .2126*linear(((c>>16)&255)/255.0)+.7152*linear(((c>>8)&255)/255.0)+.0722*linear((c&255)/255.0);}
    static void contrast(int a,int b){double x=lum(a),y=lum(b);if((Math.max(x,y)+.05)/(Math.min(x,y)+.05)<4.5)throw new AssertionError("Contrast");}
    public static void main(String[] args){
        for(boolean dark:new boolean[]{false,true}){
            contrast(DesignTokens.text(dark),DesignTokens.surface(dark));
            double x=lum(DesignTokens.fieldBorder(dark)),y=lum(DesignTokens.surface(dark));
            if((Math.max(x,y)+.05)/(Math.min(x,y)+.05)<3)throw new AssertionError("Field border contrast");
            contrast(DesignTokens.muted(dark),DesignTokens.background(dark));
            contrast(DesignTokens.accent(dark),DesignTokens.surface(dark));
            contrast(DesignTokens.positive(dark),DesignTokens.surface(dark));
            contrast(DesignTokens.negative(dark),DesignTokens.surface(dark));
        }
        contrast(DesignTokens.WHITE,DesignTokens.ACTION);
        if(DesignTokens.TOUCH_TARGET<48||DesignTokens.CARD_RADIUS!=16)throw new AssertionError("Dimensions");
        System.out.println("PASS design tokens");
    }
}
