package cz.servercore;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import java.util.Locale;

final class CorePlaceholders extends PlaceholderExpansion {
    private final ServerCore plugin; private final Ledger ledger;
    private CorePlaceholders(ServerCore p,Ledger ledger){plugin=p;this.ledger=ledger;}
    static Runnable connect(ServerCore p,EconomyModule economy){CorePlaceholders e=new CorePlaceholders(p,economy.ledger);if(!e.register())throw new IllegalStateException("Cannot register ServerCore placeholders");return ()->e.unregister();}
    @Override public String getIdentifier(){return "servercore";}
    @Override public String getAuthor(){return "BlockSlashNetwork";}
    @Override public String getVersion(){return "0.5.1";}
    @Override public boolean persist(){return true;}
    @Override public String onRequest(OfflinePlayer player,String params){
        if(player==null||!ledger.has(player.getUniqueId()))return null;
        return switch(params.toLowerCase(Locale.ROOT)){case "balance"->Ledger.decimal(ledger.balance(player.getUniqueId()));case "bank"->Ledger.decimal(ledger.bank(player.getUniqueId()));default->null;};
    }
}
