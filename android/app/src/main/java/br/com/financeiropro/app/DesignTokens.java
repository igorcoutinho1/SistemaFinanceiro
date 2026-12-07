package br.com.financeiropro.app;

/** Shared Financeiro PRO visual contract (web tokens.css). */
final class DesignTokens {
    static final int SPACE_1=4, SPACE_2=8, SPACE_3=12, SPACE_4=16, SPACE_5=20, SPACE_6=24, SPACE_8=32;
    static final int CONTROL_RADIUS=8, CARD_RADIUS=16, TOUCH_TARGET=48;
    static final int ACTION=0xFF1D4ED8, WHITE=0xFFFFFFFF;
    static int background(boolean dark){return dark?0xFF111317:0xFFF4F5F7;}
    static int surface(boolean dark){return dark?0xFF1C2027:WHITE;}
    static int text(boolean dark){return dark?0xFFF1F3F6:0xFF18212E;}
    static int muted(boolean dark){return dark?0xFFBAC3D0:0xFF475569;}
    static int fieldBorder(boolean dark){return dark?0xFF8794A5:0xFF64748B;}
    static int border(boolean dark){return dark?0xFF414956:0xFFD5DBE3;}
    static int accent(boolean dark){return dark?0xFF93B9FF:ACTION;}
    static int positive(boolean dark){return dark?0xFF86EFAC:0xFF166534;}
    static int negative(boolean dark){return dark?0xFFFCA5A5:0xFFB91C1C;}
    static int selection(boolean dark){return dark?0xFF202F4D:0xFFE8EFFF;}
    private DesignTokens(){}
}
