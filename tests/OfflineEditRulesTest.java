package cz.servercore;
public final class OfflineEditRulesTest {
    public static void main(String[] args){
        assertState(OfflineEditRules.unresolved("queued"));
        assertState(OfflineEditRules.unresolved("conflict"));
        assertState(OfflineEditRules.unresolved("applying"));
        assertState(!OfflineEditRules.unresolved("applied"));
        assertState(!OfflineEditRules.unresolved("cancelled"));
        assertState(!OfflineEditRules.unresolved(null));
        assertState(OfflineEditRules.conflict(10,11,true,true,true)==null);
        assertState("inv.pending.expired".equals(OfflineEditRules.conflict(10,10,true,true,true)));
        assertState("inv.pending.revoked".equals(OfflineEditRules.conflict(10,11,true,true,false)));
        assertState("inv.pending.changed".equals(OfflineEditRules.conflict(10,11,false,true,true)));
        assertState("inv.pending.changed".equals(OfflineEditRules.conflict(10,11,true,false,true)));
        System.out.println("OfflineEditRulesTest: OK");
    }
    private static void assertState(boolean ok){if(!ok)throw new AssertionError();}
}
