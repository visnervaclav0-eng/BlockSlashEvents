package cz.servercore;
public class RulesTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void rejected(Runnable fn) { try { fn.run(); } catch(IllegalArgumentException ex) { return; } throw new AssertionError("Expected rejection"); }
    public static void main(String[] args) {
        check(Rules.speed(1,true)==0.1f); check(Rules.speed(1,false)==0.2f);
        check(Rules.speed(10,true)==1f); check(Rules.speed(10,false)==1f); check(Rules.speed(0,true)==0f);
        check(Rules.speed(5,false)>0.2f); rejected(()->Rules.speed(11,true)); rejected(()->Rules.speed(Double.NaN,false));
        check(Rules.seconds("1h30m")==5400); check(Rules.seconds("30")==30); check(Rules.seconds("2w")==1209600);
        rejected(()->Rules.seconds("5m??")); rejected(()->Rules.seconds("-1")); check(Rules.name("Home-2").equals("home-2")); rejected(()->Rules.name("a.b"));
        System.out.println("RulesTest: OK");
    }
}
