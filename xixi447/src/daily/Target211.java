package io.xixi.go447.local;

/** Model allowance is the intersection of local selection and the authenticated grant.
 * Flags, scopes and runtime never come from the PC. */
final class Target211 {
    static final String RUNTIME="0.3.0-rc.2", PROVIDER="deepseek-account", MODEL="deepseek-flash";
    static final String CHOICE=PROVIDER+"/"+MODEL;
    static final String TEXT="daily:"+MODEL, SESSION="screen:session";
    static boolean pinned(String tree){
        return ScreenPin.TREE.matches("[a-f0-9]{64}")&&ScreenPin.TREE.equals(tree)
            &&!MemoryPins.TREE.equals(tree)&&!"37f3e6d6ff604b680a01ee70438ed79babd25ebe500dd0280331f96210ba94ce".equals(tree)&&!ScreenPin.ID.isEmpty()&&!ScreenPin.VERSION.isEmpty();
    }
    static String label(){
        return pinned(ScreenPin.TREE)?ScreenPin.ID+" "+ScreenPin.VERSION+" · "+ScreenPin.TREE.substring(0,16):"尚未核实插件";
    }
    static boolean matches(String choice){return CHOICE.equals(choice);}
}
