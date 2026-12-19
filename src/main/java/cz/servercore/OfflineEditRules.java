package cz.servercore;

final class OfflineEditRules {
    private OfflineEditRules(){}
    static boolean unresolved(String status){return "queued".equals(status)||"applying".equals(status)||"conflict".equals(status);}
    static String conflict(long now,long expires,boolean revisionMatches,boolean contentsMatch,boolean permissionValid){
        if(expires<=now)return "inv.pending.expired";
        if(!permissionValid)return "inv.pending.revoked";
        if(!revisionMatches||!contentsMatch)return "inv.pending.changed";
        return null;
    }
}
