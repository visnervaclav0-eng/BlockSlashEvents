package cz.servercore;
final class EnchantRules {
    static final int VANILLA_MAX=255,EXTENDED_MAX=100000;
    private EnchantRules(){}
    static double extraSharpness(int customLevel,int vanillaLevel){
        return extraDamage(customLevel,vanillaLevel,0.5);
    }
    static double extraDamage(int customLevel,int vanillaLevel,double scale){
        return vanillaLevel==VANILLA_MAX&&customLevel>VANILLA_MAX&&customLevel<=EXTENDED_MAX?(customLevel-VANILLA_MAX)*scale:0;
    }
}
