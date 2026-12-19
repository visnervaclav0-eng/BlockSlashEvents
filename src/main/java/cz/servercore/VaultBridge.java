package cz.servercore;

import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.ServicePriority;
import java.util.*;

/** Loaded only when Vault is present. Accounts are global across worlds. */
final class VaultBridge extends AbstractEconomy {
    private final ServerCore plugin;
    private final EconomyModule economy;
    private final Ledger ledger;
    private VaultBridge(ServerCore p,EconomyModule e){plugin=p;economy=e;ledger=e.ledger;}
    static void register(ServerCore p,EconomyModule e){p.getServer().getServicesManager().register(Economy.class,new VaultBridge(p,e),p,ServicePriority.Normal);}
    @Override public boolean isEnabled(){return plugin.isEnabled();}
    @Override public String getName(){return "ServerCore";}
    @Override public boolean hasBankSupport(){return false;}
    @Override public int fractionalDigits(){return 2;}
    @Override public String format(double amount){try{return economy.format(Ledger.fromDouble(amount));}catch(IllegalArgumentException ex){return Double.toString(amount);}}
    @Override public String currencyNamePlural(){return economy.unit(true);}
    @Override public String currencyNameSingular(){return economy.unit(false);}
    private UUID id(String n){return n==null?null:ledger.find(n);}
    private UUID id(OfflinePlayer p){return p==null?null:p.getUniqueId();}
    private boolean account(UUID id){return id!=null&&ledger.has(id);}
    private double balance(UUID id){return account(id)?ledger.balance(id)/100.0:0;}
    private boolean has(UUID id,double n){try{return account(id)&&ledger.balance(id)>=Ledger.fromDouble(n);}catch(IllegalArgumentException ex){return false;}}
    private EconomyResponse change(UUID id,double n,String op){
        try{if(!account(id))return fail(id,"eco.account");long cents=Ledger.fromDouble(n);long result=ledger.change(id,op,cents,"VAULT");return new EconomyResponse(cents/100.0,result/100.0,EconomyResponse.ResponseType.SUCCESS,null);}
        catch(IllegalArgumentException ex){return fail(id,ex.getMessage());}catch(Exception ex){plugin.getLogger().warning("Vault transaction failed: "+ex);return fail(id,"eco.save");}
    }
    private EconomyResponse fail(UUID id,String key){return new EconomyResponse(0,balance(id),EconomyResponse.ResponseType.FAILURE,economy.t(key));}
    private EconomyResponse unsupported(){return new EconomyResponse(0,0,EconomyResponse.ResponseType.NOT_IMPLEMENTED,economy.t("eco.bank"));}
    @Override public boolean hasAccount(String name){return account(id(name));}
    @Override public boolean hasAccount(OfflinePlayer p){return account(id(p));}
    @Override public boolean hasAccount(String n,String w){return hasAccount(n);}
    @Override public boolean hasAccount(OfflinePlayer p,String w){return hasAccount(p);}
    @Override public double getBalance(String n){return balance(id(n));}
    @Override public double getBalance(OfflinePlayer p){return balance(id(p));}
    @Override public double getBalance(String n,String w){return getBalance(n);}
    @Override public double getBalance(OfflinePlayer p,String w){return getBalance(p);}
    @Override public boolean has(String n,double amount){return has(id(n),amount);}
    @Override public boolean has(OfflinePlayer p,double amount){return has(id(p),amount);}
    @Override public boolean has(String n,String w,double amount){return has(n,amount);}
    @Override public boolean has(OfflinePlayer p,String w,double amount){return has(p,amount);}
    @Override public EconomyResponse withdrawPlayer(String n,double a){return change(id(n),a,"withdraw");}
    @Override public EconomyResponse withdrawPlayer(OfflinePlayer p,double a){return change(id(p),a,"withdraw");}
    @Override public EconomyResponse withdrawPlayer(String n,String w,double a){return withdrawPlayer(n,a);}
    @Override public EconomyResponse withdrawPlayer(OfflinePlayer p,String w,double a){return withdrawPlayer(p,a);}
    @Override public EconomyResponse depositPlayer(String n,double a){return change(id(n),a,"deposit");}
    @Override public EconomyResponse depositPlayer(OfflinePlayer p,double a){return change(id(p),a,"deposit");}
    @Override public EconomyResponse depositPlayer(String n,String w,double a){return depositPlayer(n,a);}
    @Override public EconomyResponse depositPlayer(OfflinePlayer p,String w,double a){return depositPlayer(p,a);}
    @Override public boolean createPlayerAccount(String n){if(n==null||!org.bukkit.Bukkit.isPrimaryThread())return false;if(hasAccount(n))return false;for(OfflinePlayer p:plugin.getServer().getOfflinePlayers())if(n.equalsIgnoreCase(p.getName()))return createPlayerAccount(p);return false;}
    @Override public boolean createPlayerAccount(OfflinePlayer p){if(!org.bukkit.Bukkit.isPrimaryThread()||p==null||hasAccount(p)||(!p.hasPlayedBefore()&&!p.isOnline()))return false;try{ledger.register(p.getUniqueId(),p.getName());return true;}catch(Exception ex){return false;}}
    @Override public boolean createPlayerAccount(String n,String w){return createPlayerAccount(n);}
    @Override public boolean createPlayerAccount(OfflinePlayer p,String w){return createPlayerAccount(p);}
    @Override public EconomyResponse createBank(String n,String p){return unsupported();}
    @Override public EconomyResponse createBank(String n,OfflinePlayer p){return unsupported();}
    @Override public EconomyResponse deleteBank(String n){return unsupported();}
    @Override public EconomyResponse bankBalance(String n){return unsupported();}
    @Override public EconomyResponse bankHas(String n,double a){return unsupported();}
    @Override public EconomyResponse bankWithdraw(String n,double a){return unsupported();}
    @Override public EconomyResponse bankDeposit(String n,double a){return unsupported();}
    @Override public EconomyResponse isBankOwner(String n,String p){return unsupported();}
    @Override public EconomyResponse isBankOwner(String n,OfflinePlayer p){return unsupported();}
    @Override public EconomyResponse isBankMember(String n,String p){return unsupported();}
    @Override public EconomyResponse isBankMember(String n,OfflinePlayer p){return unsupported();}
    @Override public List<String> getBanks(){return List.of();}
}
