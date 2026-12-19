# ServerCore 0.5.1 — vývojová verze

Vlastní serverový plugin inspirovaný CMI, nikoli jeho kopie. Cílová platforma: Minecraft Java Edition, Paper nebo Spigot 1.21.x, serverová Java 21. Kompilační API: Spigot 1.21.1. Žádné povinné další pluginy; LuckPerms je volitelný a používá se standardní Bukkit permission API. Vault je volitelný pro napojení ekonomiky a PlaceholderAPI pro externí placeholdery. JDBC ovladače SQLite a MySQL se přibalují během Maven buildu; výchozí ekonomika nadále používá soubor.

## Stav sestavení

- Zdrojový kód, plugin.yml, config.yml, Maven projekt a GitHub Actions jsou součástí tohoto ZIPu.
- Lokální testy RulesTest, LedgerTest, LocaleTest, KitRulesTest, CommandVisibilityTest, PriorityRulesTest, BlockJournalTest (včetně EnchantRules) ExtraLedgerTest a OfflineEditRulesTest prošly na Java 21. Syntaktická analýza všech 25 Java zdrojových souborů prošla; není to ověření typů a API.
- Úplná kompilace proti Spigot API **nebyla v prostředí tvorby ověřena**: Maven, Spigot API, Vault API, PlaceholderAPI ani JDBC ovladače zde nebyly nainstalované a vzdálený repozitář nebyl dostupný. JAR tedy není součástí ZIPu.
- Funkčnost příkazů na reálném serveru dosud nebyla otestována. První sestavení a zkoušení proveď na testovacím serveru, ne na produkčním serveru.

## Nové ve verzi 0.5.1 — offline editor inventáře s permission

Příkaz /invsee <hráč> edit nyní funguje i pro známého offline hráče s posledním snapshotem inventáře uloženým při odpojení. Toto není přímá změna souborů playerdata/NBT za běhu serveru; připravená změna se provede při dalším připojení. Moderace a bany zůstávají beze změny.

### Oprávnění LuckPerms

Prohlížení online inventáře: servercore.command.invsee.
Online editace navíc: servercore.command.invsee.edit.
Prohlížení offline kopie navíc: servercore.command.invsee.offline.
Offline editace navíc: servercore.command.invsee.offline.edit (výchozí false, záměrně není v servercore.admin).

Příklad pro vlastní skupinu admin (nahraď skupinu nebo konkrétního uživatele podle serveru):

    /lp group admin permission set servercore.command.invsee true
    /lp group admin permission set servercore.command.invsee.edit true
    /lp group admin permission set servercore.command.invsee.offline true
    /lp group admin permission set servercore.command.invsee.offline.edit true

Povolení pouze důvěryhodným administrátorům: editor umožňuje kopírovat a mazat předměty, stejně jako původní online editor. Běžným hráčům nedávej toto oprávnění. Přístup k jednotlivým zálohám, jejich vytváření, obnově či odstranění používá příslušné samostatné permission /invsave, /invload, /invcheck, /invlist a /invremove.

### Použití

- /invsee Hrac: prohlédne online inventář nebo poslední offline kopii.
- /invsee Hrac edit: otevře editor. Levým kliknutím ve svém inventáři vyber šablonu, levým kliknutím nahoře ji nakopíruj do konkrétního slotu, pravým kliknutím nahoře slot vymaž. Zelené tlačítko uloží změny; červené a zavření okna editor zruší. XP se tímto editorem nemění.
- /invsee Hrac pending: vypíše stav poslední offline operace, autora a případné ID zálohy.
- /invsee Hrac cancel confirm: zruší čekající/nejasnou operaci; nevrátí změny již provedené. V případě nejasného stavu nejprve zkontroluj skutečný inventář a zálohu. Stav a zrušení jsou dostupné i ze serverové konzole.

Při uložení se ověří oprávnění, že se hráč ještě nepřipojil a že původní offline snapshot má stejnou revizi i obsah. Povolena je jen jedna nevyřešená operace na hráče. Fronta je uložená v inventories.yml, obsahuje původní a nový inventář, ID autora a platnost (výchozí 7 dní, konfigurovatelná 1–30 dní). Při přihlášení se znovu porovná skutečný načtený inventář a revize, a pokud je autor online, jeho aktuální oprávnění. Pokud je offline, zpracuje se dříve schválená úprava. Po odebrání oprávnění tedy výslovně zruš jeho čekající operace, nebo v config.yml nastav inventory.offline-edit-require-online-editor: true, kdy musí být autor při aplikaci online s platnými oprávněními. Funkci lze vypnout inventory.offline-edits-enabled: false.

Před změnou se vytvoří standardní záloha (pokud limit záloh dovolí), operace se zapíše jako applying, poté se změní inventář a požádá server o uložení playerdata. Pokud původní stav nesouhlasí, vypršela platnost, je plný limit záloh, nebo nastane jiná chyba, operace se neprovede nebo zůstane v nejasném stavu k ruční kontrole. Nejasný stav po pádu se automaticky neopakuje. Nejde o společnou atomickou transakci se souborem playerdata. Hráč po úspěšné změně dostane upozornění a server zapisuje autora i ID zálohy do konzole. Oprávnění, zpracování při reálném připojení, konflikty s pluginy a stav playerdata po pádu je nutné otestovat na kopii serveru.

Testovací plán: vytvoř offline snapshot logoutem; z účtu bez nové permission ověř odmítnutí editoru; povol permission a edituj; ověř stav pending a odmítnutí druhé změny; restartuj server; přihlas cílového hráče a ověř inventář i zálohu; změň mezitím původní inventář na testovacím serveru a ověř, že konflikt nepřepíše novější obsah. Ověř zrušení, vypršení platnosti, odebrání oprávnění online autorovi, plný limit záloh, přihlášení při otevřeném editoru a ochranu GUI před odnášením kopií.

## Nové ve verzi 0.5.0: World, Server & Player Update

31 nových hlavních příkazů. Výchozí oprávnění jsou uvedena v plugin.yml. Většinou stačí servercore.command.<příkaz>; administrativní podoperace mají i vlastní oprávnění. Překlady CZ, ENG, SK, ES jsou součástí. Texty nastavené správcem (důvody, zprávy, hologramy atd.) se nepřekládají automaticky.

### Moderace

| Příkaz | Funkce |
|---|---|
| /ban <hráč> [důvod] | Trvalý zákaz vstupu |
| /tempban <hráč> <čas> [důvod] | Dočasný zákaz (např. 1d) |
| /unban <hráč> | Zrušení vlastního banu ServerCore |
| /mute <hráč> [důvod], /tempmute <hráč> <čas> [důvod], /unmute <hráč> | Omezení chatu |
| /warn <hráč> [důvod], /warnings <hráč> | Varování a poslední záznamy |
| /modhistory <hráč> | Historie trestů |
| /setjail | Uloží bezpečné místo vězení |
| /jail <hráč>, /unjail <hráč> | Omezení pohybu na okolí vězení (10 bloků), propuštění |

Ukládá se podle UUID známých hráčů do moderation.yml. Ban/mute se vztahují pouze na systém ServerCore, ne na LiteBans nebo vanilla seznam. Mute omezuje běžný Bukkit chat a známé příkazy zpráv, nenahrazuje integraci se všemi chatovými pluginy; vlastní ServerCore msg/reply a mail send prověřují mute přímo. Historie a varování jsou omezeny na posledních 100 záznamů, výpis na 10. Délka dočasných trestů nejvýše rok. OP a chránění online hráči mají ochranu proti zásahu jiným hráčem; konzole ji může obejít. Offline ochrana kontroluje OP, nikoli libovolná offline LuckPerms oprávnění. Jail je omezení polohy, ne kompletní izolace; vyžaduje bezpečné stále načtené místo. Testuj smrt, jiná TP, portály a ostatní pluginy. Přesměrování přes /priority zkontroluj zvlášť. Nejde o ochranu konzole nebo anticheat.

### Hráči, ekonomika a pohyb

| Příkaz | Funkce |
|---|---|
| /afk, /afklist | Ruční a automatické AFK, seznam viditelných AFK hráčů |
| /daily | Denní peněžní odměna, jedenkrát za den UTC |
| /stats [hráč] | Čas ve hře, zabití hráčů a mobů, úmrtí (online) |
| /mail send <hráč> <text> | Pošta pro známé online i offline hráče |
| /mail read [strana], /mail clear confirm, /mail toggle | Čtení, smazání a přepnutí pošty |
| /bank, /bank deposit <částka>, /bank withdraw <částka> | Osobní bankovní účet a peněženka |
| /flycharge <sekundy> | Zaplacení dočasného letu (1–3600 s), musí být povoleno v config.yml |
| /elytraboost | Zrychlení při letu na elytře s cooldownem 10 s |
| /scoreboard | Zapnutí/vypnutí základního osobního bočního panelu |

Výchozí AFK 300 sekund bez pohybu/otočení, interakce, chatu či příkazu; nejde o antiafk detekci. Denní odměna 25.00 ve výchozí konfiguraci. Bankovní přesuny, denní odměna i příznak vyzvednutí jsou součástí jedné atomické ekonomické transakce. Bankovní zůstatek je oddělený od Vault peněženky, nejedná se o sdílené Vault bankovní API. Pošta má limit 50 zpráv ve schránce, 250 znaků na zprávu a 3 s cooldown. FlyCharge je výchozí vypnuto a pouze pro oprávněné, účtuje nastavenou cenu za sekundu; let končí při odpojení, bez refundace. Scoreboard je jednoduchý opt-in panel, nepřebírá scoreboard jiného pluginu. TAB a grafické prefixy zůstávají na později.

### Světy, hologramy a recepty

- /hologram create <id> <text>, /hologram text <id> <text>, /hologram move <id>, /hologram remove <id>, /hologram list. Znak | oddělí řádky textu. TextDisplay se obnovuje z world-extra.yml v načtených chunkech, nejvýše 200 hologramů.
- /portal setfrom <id> a /portal setto <id>: postav se na zdrojový blok a potom na bezpečný cíl. Vstup na registrovaný blok vyvolá teleport; funguje i mezi načtenými světy. /portal remove <id>, /portal list. Oprávnění .portal.use (výchozí všichni), správa .portal.manage (OP); cooldown 3 s. Není to grafický portál ani úplná náhrada Velocity.
- /elevator set <id> <patro>, /elevator go <id> <patro>, /elevator remove <id> <patro>, /elevator list. K použití musí hráč stát do dvou bloků od některého registrovaného patra téhož výtahu. Výtah používá jednorázový teleport a ověřuje bezpečné cíle, nikoli pohyblivou plošinu.
- /spawner info, /spawner type <mob>, /spawner delay <min-ticky> <max-ticky>, /spawner count <1–16>. Upraví běžný spawner, na který se správce dívá do vzdálenosti 6 bloků. /spawnmob <mob> [1–10] přivolá moby. Pouze důvěryhodní správci.
- /recipe add <id> <výsledek> <počet> <surovina1> [surovina2 až 9], /recipe remove <id>, /recipe list. Vytváří základní recepty bez tvaru s běžnými materiály, vlastní namespaced klíče a trvalé uložení. Neobsahuje NBT ingredience ani GUI editor. Ověř konflikty existujících receptů.

Příklady:

    /hologram create spawn &bBlockSlashNetwork | &fVítej!
    /portal setfrom survival
    /portal setto survival
    /elevator set tower 1
    /elevator set tower 2
    /elevator go tower 2
    /spawner type zombie
    /recipe add testdiamond DIAMOND 1 GOLD_INGOT IRON_INGOT

Ukázkový recept ovlivňuje ekonomiku; do produkce jej nedávej bez vlastního rozhodnutí.

### Serverové funkce

- /announce add <id> <interval> <text>, /announce remove <id>, /announce list: opakované texty, nejméně 30 sekund, nejvýše 7 dní.
- schedule add <id> <interval> <příkaz bez lomítka>, schedule remove <id>, schedule list: pouze serverová konzole. Funkce je ve výchozím stavu vypnutá; zapíná se extras.scheduled-commands-enabled. Příkazy se spouštějí jako konzole, jen důvěryhodný správce může měnit server-extra.yml. Po restartu začíná nový interval, bez zpětného dohánění. Nikdy nedávej uživatelům přístup k těmto souborům.
- /bossbar set <barva> <0–100> <text>, /bossbar clear: globální jednoduchý bossbar, trvalé nastavení, přidá se i novým hráčům.
- backup create <id> confirm, backup list: pouze konzole. Záloha vlastních dat ServerCore jako ZIP ve složce plugins/ServerCore/backups, včetně aktuálního snapshotu ekonomiky i při SQL. Maximálně 64 MiB a synchronní zápis, může krátce zatížit server. Nezálohuje Minecraft světy, jiné pluginy ani serverové konfigurace mimo ServerCore; pro úplnou zálohu zastav server a použij systém hostingu. Záloha může obsahovat citlivé údaje včetně hesla MySQL v config.yml a soukromé hráčské pošty, nesdílej ji. Obnovení ručně pouze za vypnutého serveru; v režimu SQL je nutné obnovit i správnou databázi, pouhé nahrazení economy.properties aktivní DB nepřepíše.

### SQLite, MySQL a PlaceholderAPI

Economy.storage: file (výchozí), sqlite nebo mysql. Nastavení v config.yml, vyžaduje restart. SQLite používá economy.db; MySQL vyžaduje existující vyhrazenou databázi, JDBC URL a přístupové údaje v economy.mysql. Doporučené nastavení TLS s ověřováním identity serveru; nevystavuj databázi veřejně. Při prvním spuštění s prázdnou databází se převezme existující economy.properties. Existující DB má přednost. Databáze ukládá jeden atomický snapshot ekonomiky s kontrolou revize. Při souběžném zápisu se odmítne změna; není určeno pro více serverů současně. Databázi ani původní soubor nemaž a neměň režim zpět na file bez exportu aktuálního snapshotu a plánu migrace. Ostatní moduly zůstávají v souborech. JDBC režimy nejsou otestované na živém serveru; CI obsahuje test SQLite ovladače z výsledného JARu, MySQL vyžaduje vlastní testovací DB. Synchronní DB IO zatím není určeno pro rozsáhlý server.

Volitelná integrace PlaceholderAPI: %servercore_balance% a %servercore_bank% pro známý hráčský účet. Tato integrace je připravena ke kompilaci s API 2.11.6; při instalaci ověř /papi parse. TAB, grafické prefixy a ostatní placeholdery zatím neimplementujeme.

### Rozšíření předchozích modulů

- Vlastní účinek až do 100000 nyní podporuje Sharpness, Smite a Bane of Arthropods na mečích a sekerách a Power na luku. Používají nativní 255 + vlastní metadata. Sharpness a Power přidávají 0,5 poškození za každý level nad 255, Smite a Bane 2,5 pro vybrané nemrtvé/členovce. Power se přenese na vystřelený šíp. Nejde o přesné vanilla chování, ostatní enchanty zůstávají do 255.
- /invsee <offline hráč> zobrazí poslední snapshot při odpojení (od této verze a při zapnutém cache-on-quit). Permission servercore.command.invsee.offline, výchozí OP. /invlist, /invcheck a /invremove lze použít i pro známé offline účty se stejnou permission. Nejde o přímé čtení playerdata NBT; verze 0.5.1 doplňuje editaci přes frontu při připojení; /invload zůstává online.
- BlockLog nově loguje výbuchy, oheň, změny související s písty a otevírání kontejnerů. Při zavření sledované truhly zaznamená rozdíl počtu předmětů podle materiálu (nikoli NBT, sloty či spolehlivé autorství při současném přístupu hráčů/hopperů). Tyto události blokují automatické vrácení předchozího záznamu na dotčeném místě. Rollback nadále pouze jednoduché hráčské bloky a žádné inventáře/truhly/exploze. Log potřebuje další zátěžové testy, asynchronní databázi a přesnou evidenci všech typů změn.

### Kontrola před nasazením

Nejdřív proveď Maven/GitHub Actions build. Na izolovaném Paper 1.21.1 serveru zkontroluj všech 31 příkazů, nepovolený účet, OP a konzoli, obnovení dat po restartu, vypršení bany/mutu, jail úniky, AFK, konflikt scoreboardu, portál a výtah v nebezpečném místě, recepty, zrušení eventu ochranným pluginem, zálohování a zátěž. Spusť SQL testy s kopiemi dat, nikdy ne s produkční ekonomikou. Zvlášť ověř přidání, odstranění a skutečné bonusové poškození vlastních enchantů a změny v kovadlině. Otestuj souběžné přístupy do truhel, odebrání/přidání předmětů, výbuchy, restart a chybné logování. Všechny moduly jsou vývojový prototyp.

## Nové ve verzi 0.4.0: předměty, inventáře a historie bloků

### Předměty

| Příkaz | Funkce |
|---|---|
| /item <materiál> [počet] | Předměty pro sebe |
| /give <hráč> <materiál> [počet], /giveall <materiál> [počet] | Předměty pro hráče |
| /itemname <text nebo clear>, /itemlore <řádek> <text>, /itemlore clear | Název a popis předmětu v ruce, barvy & |
| /iteminfo | Informace o předmětu a enchantech |
| /enchant <enchant> <level>, /unenchant <enchant> | Enchanty předmětu v ruce |
| /unbreakable [true nebo false], /durability <zbývající> | Nezničitelnost a zbývající životnost |
| /more [počet], /head [hráč] | Doplnění stacku a hlava hráče |
| /itemcmdata <číslo nebo clear>, /hideflags [true nebo false] | CustomModelData a viditelnost informací |
| /anvil, /grindstone, /stonecutter, /smithingtable, /enchantingtable | Virtuální pracovní stanice (některé jen Paper podle podpory API) |

Příkazy pro předměty jsou výchozí OP. Pro enchanty nad běžný limit do 255 je navíc potřeba servercore.command.enchant.unsafe. Nativní Minecraft 1.21 omezuje level enchantu na 255. Pro /enchant sharpness 1000 na meči nebo sekeře se používá původní Sharpness 255 a vlastní persistentní hodnota ServerCore; vlastní efekt přidává 0,5 poškození za každý level nad 255 k běžnému přímému zásahu. Vyžaduje servercore.command.enchant.extended. Vlastní Sharpness podporuje až 100000. Nejde o přesnou simulaci Minecraft cooldownu, kritických a plošných útoků, ani o nativní level 1000. V 0.4.0 ostatní enchanty nad 255 ještě nebyly implementované; viz rozšíření 0.5.0. Při kombinování, odstranění a přenosu enchantů v kovadlině či brusce ověř zachování nebo odstranění vlastních metadat. Plugin musí být aktivní, aby zvláštní bonus fungoval.

### Inventáře

- /invsee <hráč>: náhled kopie inventáře. /invsee <hráč> edit: administrátorský editor. Vyber předmět z vlastního inventáře levým kliknutím, levým kliknutím na horní slot jej nakopíruj; pravým kliknutím horní slot smaž. Zelené tlačítko uloží, červené zruší. Při změně cílového inventáře během editace se uložení odmítne.
- /invsave <hráč> [id], /invlist <hráč>, /invcheck <hráč> <id>: uloží předměty, zbroj, offhand a XP, vypíše zálohy nebo otevře náhled.
- /invload <hráč> <id> confirm: obnoví inventář a XP po vytvoření nové zálohy aktuálního stavu. /invremove <hráč> <id> confirm: odstraní zálohu.
- Automatické zálohy při smrti (volitelně v konfiguraci) a před /clear. Soubor inventories.yml; limit 50 záloh na hráče, bez automatického mazání. Po naplnění je třeba vybrané zálohy odstranit. V původní verzi musel být hráč online; viz nová omezená offline kopie v 0.5.0. Obnovení není společná transakce s uložením světa; může duplikovat předměty, které byly mezitím uloženy jinde, proto pouze důvěryhodní administrátoři.

### Historie bloků (základ vlastní alternativy ke CoreProtect)

    /blocklog inspect
    /blocklog near
    /blocklog lookup Hrac 1h 10
    /blocklog rollback Hrac 30m 10
    /blocklog confirm
    /blocklog status

/scprotect je alias. Inspect: levé kliknutí prověří zasažený blok, pravé sousední blok na zasažené straně. Příkaz inspect znovu vypne režim. Lookup prohledá historii v okolí, hráč může být i * pro všechny, rollback musí mít konkrétní jméno. Lookup ukáže nejvýše 20 záznamů, near nejnovější v okolí 5 bloků za 24 hodin. Rollback připraví maximálně 200 změn v dosahu nejvýše 64 bloků a za období nejvýše 7 dní. Potvrzení má platnost 30 sekund.

Zaznamenává hráčské položení a zničení bloků, včetně času, světa, souřadnic, hráče a stavu před/po. Rollback je omezen na poslední zaznamenanou změnu na dané pozici a jednoduché stavební bloky (např. kámen, dřevo, vlna). Přeskočí novější změny, odlišný aktuální stav, nenačtené chunky, bloky s inventářem a další složité bloky. Nevrací obsah truhel, předměty ani ekonomiku; původně neřešil exploze, písty, WorldEdit, oheň, redstone a další nehráčské změny. Nejde o úplné CoreProtect: nezaznamenaná změna může shodu bloků zkreslit. Rollback může duplikovat dříve vytěžené suroviny a neprovádí globální atomickou transakci. Oprávnění jsou výchozí OP, oddělená pomocí servercore.blocklog.inspect, .lookup, .rollback spolu se základním servercore.command.blocklog.

Historie je v plugins/ServerCore/blocks.tsv. Vyhledávání používá posledních 50000 záznamů; soubor zatím roste bez automatické rotace. Zápisy jsou synchronní, při chybě zápisu se logování a rollback vypnou (hlásí se v konzoli). Vhodné zatím jen pro testování: nutné ověřit dopad na výkon a správný rollback na záloze světa. Nasazení na velkém serveru vyžaduje databázi, další typy událostí a testy.

### Testování nových funkcí

- Ověř itemname, lore, enchant běžného a zvýšeného levelu, odstranění enchantu a uložení předmětu přes restart. Porovnej poškození Sharpness 255 a 1000 na testovacím mobovi. Ověř, že ochrana jiným pluginem může útok zrušit.
- Ověř, že inventářové GUI neumožňuje odnášet kopie přes kliknutí, drag, hotbar, shift-click, zavření a odpojení; vyzkoušej smrt, clear, obnovu a restart.
- Na záloze testovacího světa polož a vytěž obyčejné bloky, zkontroluj inspect a lookup; vyzkoušej rollback a také jeho odmítnutí po další změně, při chybě zápisu a při vypnutém logování.
- Nové zprávy jsou zahrnuté ve všech čtyřech jazykových souborech. Kontroluj funkce rovněž z účtu bez OP.

## Nové ve verzi 0.3.2: přednosti příkazů

`/priority <plugin> <příkazy>` nastaví, na který namespace se při zadání krátkého příkazu přepíše jeho název. Více příkazů lze oddělit mezerou nebo čárkou. Například:

```
/priority litebans banip kick ban
/priority essentials home spawn
/priority servercore fly flyspeed
/priority minecraft banip=ban-ip
/priority list
/priority reset kick
/priority reset all
```

Poslední nastavení příslušného příkazu vyhrává. Vanilla Minecraft používá název `ban-ip`, ne `banip`, proto je podporována syntaxe `krátký=cílový`. Uložení předem ověří všechny cílové příkazy podle registru serveru; musí být skutečně registrované pod daným namespace. Příklady s LiteBans nebo Essentials závisí na instalované verzi pluginu a jeho skutečných názvech. Pokud jeden cíl neexistuje, neuloží se žádná část změny. Jestliže registrovaný cíl později zmizí, příkaz je zrušen s hláškou, místo spuštění jiného pluginu.

Permission `servercore.command.priority` je ve výchozím stavu jen pro OP. Změny platí globálně okamžitě a ukládají se v `config.yml` pod `commands.priorities`. Zůstávají po restartu; `/priority list` (nebo samotné `/priority`) vypíše aktuální pravidla. Reset odstraní vybraná pravidla nebo všechna. Krátké správní příkazy /priority a /servercore nelze přesměrovat. Přímý příkaz /servercore:kick nebo /litebans:kick se nikdy nepřesměruje tímto modulem.

Technické omezení: přednost používá přepis kořenového příkazu ve standardních událostech PlayerCommandPreprocessEvent a ServerCommandEvent (hráči a konzole/RCON). Nepřepisuje globální registr příkazů. Nezaručuje přesměrování programového Bukkit.dispatchCommand z jiných pluginů ani command blocků. Původní odesílatel a jeho oprávnění se nemění, argumenty včetně mezer zůstávají zachované. Našeptávač argumentů u krátkého příkazu může pocházet z původně registrovaného příkazu; krátké jméno, které není registrováno, se nemusí nabídnout. Jiný plugin, který zachytává nebo upravuje vstupní příkazy, může mít konflikt, proto zkontroluj i případná omezení podle světů.

Pro ověření existence cíle je použito veřejné getCommandMap runtime serveru (pouze čtení, přes reflexi kvůli Spigot 1.21.1). Pokud ho server neposkytne, lze ověřit jen cíle typu Bukkit PluginCommand. Neregistrované cíle se odmítají; registr příkazů se neupravuje. Test PriorityRulesTest ověřuje přepis, zachování argumentů, explicitní namespace, seznamy a neplatné vstupy. Ověření konkrétních pluginů, oprávnění, serverového command map a konfliktů je nutné na testovacím serveru.

## Nové ve verzi 0.3.1: namespace příkazů

- `/showdomain false` skryje z hlavního našeptávače všechny příkazy obsahující dvojtečku (např. `/minecraft:give`, `/litebans:kick`, `/servercore:kits`). Běžné příkazy jako `/kick`, `/kits` zůstanou viditelné podle oprávnění.
- `/showdomain true` zruší filtr ServerCore.
- `/showdomain` zobrazí aktuální stav.
- Platí pro všechny hráče, i OP. Permission: `servercore.command.showdomain` (výchozí OP). Příkaz funguje i v konzoli.
- Výchozí stav je false; ukládá se do `config.yml` pod `commands.show-domain`. Změna obnoví seznam příkazů připojeným hráčům a přežije restart. Nově připojení hráči dostávají filtrovaný seznam automaticky.
- Filtr upravuje pouze kořenové názvy příkazů posílané klientovi, ne registraci příkazů, oprávnění ani argumenty (např. `minecraft:stone` v příkazu /give). Ručně zadané příkazy zůstávají proveditelné podle běžných oprávnění. Některé klienty mohou ručně zadaný příkaz, který není v jejich stromu, označit červeně.
- Pro funkci true nech v `spigot.yml` nastavené `commands.send-namespaced: true` a povolené našeptávání. Pokud namespace skryje server nebo jiný plugin, ServerCore je nemůže bezpečně vrátit. Vlastní nápověda nebo výpisy jiných pluginů mohou namespace stále obsahovat. Nejde o bezpečnostní blokování příkazů.

Test před nasazením: jako OP ověř, že po /showdomain false zmizí všechny názvy s dvojtečkou při psaní /, krátké příkazy zůstanou, /servercore:ping lze ručně použít, a /showdomain true nabídky obnoví. Z běžného účtu zkontroluj oprávnění. Ověř opět po připojení a restartu.

## Nové ve verzi 0.3.0: kity a editor

`/kits` (alias `/kit`) otevře GUI o 27 slotech s pěti bannery vedle sebe. Levým kliknutím se vyzvedne příslušný kit, pokud má hráč oprávnění, volný inventář a uplynul cooldown. `/kits Delta+` vyzvedne kit přímo; názvy nejsou citlivé na velikost písmen. Delta+ přijímá i název deltaplus.

| Kit | Banner | Permission | Ukázkový počáteční obsah |
|---|---|---|---|
| Default | GRAY_BANNER | servercore.kit.default | Kamenný krumpáč, 8 chlebů |
| VIP | YELLOW_BANNER | servercore.kit.vip | Kamenný krumpáč, 12 chlebů, 16 pochodní |
| MVP | ORANGE_BANNER | servercore.kit.mvp | Železný krumpáč, 16 chlebů, 16 pochodní |
| Delta | BLUE_BANNER | servercore.kit.delta | Železný krumpáč a meč, 20 chlebů |
| Delta+ | LIGHT_BLUE_BANNER | servercore.kit.deltaplus | Železný krumpáč, meč a sekera, 24 chlebů |

Výchozí knižní obsah je pouze ukázka, ne finální balance serveru. Každý kit má ve výchozím stavu vlastní cooldown 24 hodin. Default je povolen všem, ostatní mají výchozí oprávnění OP, případně je uděl LuckPerms skupinám. `/kits` vyžaduje `servercore.command.kits` (výchozí všichni), editor navíc `servercore.command.kits.edit` (výchozí OP). Žádný resource pack není potřeba.

### Editor

1. Připrav si požadované předměty (včetně enchantů, názvů, lore) do vlastního inventáře.
2. Napiš `/kits edit VIP` (nebo Default, MVP, Delta, Delta+).
3. Horní inventář zobrazuje aktuální obsah. Levým kliknutím na předmět ve spodním inventáři se do prvního prázdného slotu vytvoří kopie celého stacku; originál zůstane ve spodním inventáři.
4. Pravým kliknutím na horní předmět se odstraní jeho šablona. Maximální kapacita je 36 stacků.
5. Zelené tlačítko uloží obsah, červené jej zahodí. Zavření okna bez uložení změny zahodí. Inventářové přesuny, přetahování, shift-click a hotbar klávesy jsou v editoru blokovány.

Nastavení se po prvním startu vytvoří v `plugins/ServerCore/kits.yml` a ukládá se podle UUID. Obsah a časy posledního vyzvednutí přetrvají restart. Cooldown každého kitu lze nastavit pod `kits.<id>.cooldown-seconds` (např. 86400); po ruční úpravě zastaveného serveru jej znovu spusť. Nula znamená neomezené vyzvedávání, používej ji opatrně. ID Delta+ je deltaplus. Souběžné editace jsou kontrolované podle revize a zastaralý editor nesmí přepsat změny.

Při plném inventáři se žádná část kitu nevydá a cooldown se nespotřebuje. Cooldown se zapisuje před vydáním předmětů; zápis dat a Minecraft inventáře není společná databázová transakce, takže náhlý pád serveru může výjimečně spotřebovat vyzvednutí bez dodání kitu. Na velkém serveru bude nutné otestovat synchronní zápis. Před nasazením zálohuj data.

Příklad LuckPerms (názvy skupin si uprav podle skutečnosti):

```
/lp group default permission set servercore.kit.default true
/lp group vip permission set servercore.kit.vip true
/lp group mvp permission set servercore.kit.mvp true
/lp group delta permission set servercore.kit.delta true
/lp group deltaplus permission set servercore.kit.deltaplus true
/lp group admin permission set servercore.command.kits.edit true
```

Skupiny dostávají jen svůj kit a zděděná oprávnění, pokud sis je nastavil v LuckPerms. GUI a editor jsou lokalizované ENG/CZ/SK/ES přes `/primlaunguage CZ` (fungují i původní aliasy). Testy KitRulesTest ověřují název Delta+, časové omezení a algoritmus bezpečného vložení stacků; skutečné GUI, serializace ItemStack a oprávnění je nutné otestovat v Paper/Spigot.

## Nové ve verzi 0.2.0: jazyk a ekonomika

### Hlavní jazyk pluginu

`/primlaungugage ENG` – angličtina; `CZ` – čeština (výchozí); `SK` – slovenština; `ES` – španělština. Bez argumentu zobrazí aktuální jazyk. Fungují i aliasy `/primarylanguage`, `/primlanguage` a `/primlaunguage`. Změna vyžaduje `servercore.command.primlaungugage` (výchozí OP), platí globálně, ihned a ukládá se do `config.yml` pod `primary-language`. Znovu otevři již otevřená GUI, aby dostala nový titulek. Všechny čtyři jazykové soubory `messages_CZ.properties`, `messages_ENG.properties`, `messages_SK.properties`, `messages_ES.properties` jsou kopírovány do `plugins/ServerCore/` a lze je upravit v UTF-8. Měň hodnoty za `=`, nikoli klíče a značky `{0}`, `{1}` apod. Po editaci použij `/servercore reload`.

Přeložené jsou vlastní zprávy a popisy příkazů ServerCore, hlášky, chyby a vlastní GUI. Názvy příkazů, Minecraft materiály, hráčská jména a technické kódy auditních záznamů se nemění. Texty vanilla Minecraftu a jiných pluginů, včetně jejich vlastních chyb, tento přepínač neovládá. Měna se nastavuje nezávisle v konfiguraci.

### Ekonomické příkazy

| Příkaz | Funkce |
|---|---|
| `/balance [hráč]`, `/bal`, `/money` | Zůstatek; cizí zůstatek vyžaduje .others |
| `/baltop [strana]`, `/balancetop` | Nejbohatší hráči, 10 na stránku |
| `/pay <hráč> <částka>` | Platba známému online/offline hráči |
| `/paytoggle` | Přepnutí příjmu plateb, trvalé |
| `/eco give/take/set <hráč> <částka>` | Administrace peněz, také přes `/money give/take/set` |
| `/eco reset <hráč>` | Obnovení počátečního zůstatku |
| `/worth [materiál]`, `/worthlist [strana]` | Cena za kus a ceník |
| `/setworth <materiál> <cena>` | Nastavení ceny za kus, cena 0 = zákaz prodeje |
| `/sell hand`, `/sell all`, `/sell <materiál>` | Prodej oceněných běžných předmětů z inventáře |
| `/sellgui` | Menu pro prodej předmětů z ruky nebo všech oceněných předmětů; kliknutí prodává |
| `/transactions [hráč]`, `/moneyhistory` | Posledních 10 záznamů účtu |

Výchozí zůstatek 100.00 $, maximální zůstatek 1 miliarda, přesnost dvě desetinná místa, desetinná tečka i čárka. Daň z plateb je výchozí 0, v `economy.pay-tax-basis-points` lze např. 100 = 1 %. Daň hradí odesílatel nad rámec platby a je odstraněna z oběhu. Měnu lze nastavit pomocí `currency-symbol`, `currency-singular` a `currency-plural`. Ceny v `economy.worth` jsou za kus. Prodej nepřijímá předměty s metadaty (např. enchantované, pojmenované nebo vlastní) ani vybavenou zbroj či offhand. Změna počátečního zůstatku a Vault provideru vyžaduje restart.

Účty podle UUID, zůstatky, příjem plateb a posledních 1000 transakcí celého serveru jsou v `plugins/ServerCore/economy.properties`. Peněžní převody zapisují jediný atomický snapshot, synchronizovaný a bez mezistavů. Při chybě zápisu se peněžní transakce neprovede. U prodeje se v případě chyby zápisu obnoví inventář v paměti. Náhlý pád serveru mezi uložením inventáře Minecraftu a ekonomiky však nemá zajištěnou společnou atomickou transakci. Pravidelně zálohuj data. Tento prototyp používá synchronní zápis celého snapshotu, nikoli databázi, a není určen pro rozsáhlou produkční ekonomiku bez dalších zátěžových testů.

Vault: nainstaluj Vault, pouze pokud chceš ekonomiku používat i v jiných pluginech. ServerCore se registruje jako vlastní globální poskytovatel ekonomiky přes Vault API 1.7. Nemá bankovní účty; neposkytuje kompatibilitu s více současnými poskytovateli. Nekombinuj ho s aktivní ekonomikou CMI nebo EssentialsX bez vyřešení konfliktu. Vault integrace a GUI zatím nebyly otestovány na skutečném serveru. Po sestavení ověř, že Vault jako ekonomiku skutečně používá ServerCore.

### Příklad oprávnění

- `servercore.command.balance`, `.pay`, `.paytoggle`, `.baltop`, `.worth`, `.worthlist`, `.sell`, `.sell.all`, `.sellgui`, `.transactions`, `.money`: běžní hráči (prefix všech je `servercore.command.`).
- `servercore.command.balance.others`, `servercore.command.transactions.others`, `servercore.command.setworth`: OP.
- `servercore.command.eco` a samostatné `servercore.command.eco.give`, `.take`, `.set`, `.reset`: OP. Při delegování jednotlivé operace je potřeba základní permission i její podoprávnění.
- `/lp group admin permission set servercore.command.primlaungugage true` povolí správu jazyka skupině admin, pokud existuje.

## Jak vyrobit JAR online bez instalace

1. Rozbal ZIP. V GitHubu vytvoř vlastní soukromý repozitář `ServerCore` a přidej README, pokud je potřeba.
2. Nahraj obsah rozbalené složky `ServerCore` do kořene repozitáře. V kořeni musí být `pom.xml`, `src`, `tests`, `.github` a README. Nenahrávej pouze samotný ZIP.
3. Pokud se skrytá složka `.github` nenahrála, vytvoř přes Add file > Create new file přesně `.github/workflows/build.yml` a vlož do ní obsah přiloženého souboru. Podobně ověř ostatní složky a soubory.
4. Commit spusť na výchozí větvi. Na kartě Actions otevři workflow `Build ServerCore JAR`. Pokud neběží, použij Run workflow; případně je nutné Actions nejprve povolit podle pravidel účtu.
5. Po úspěšném zeleném běhu najdi Artifacts > `ServerCore-JAR` a stáhni ZIP. Uvnitř bude `ServerCore.jar`. Pokud build selže, stáhni/předej výpis chyby z kroku Build plugin; nevydávej neúspěšný build za hotový plugin.
6. JAR nahraj do `plugins/` na testovacím Paper/Spigot serveru 1.21.x s Java 21. Server normálně restartuj. Nevkládej ho do klientského Minecraftu.

Alternativně na počítači, kde je Java 21 a Maven, spusť v kořeni `mvn clean package`. Výstup: `target/ServerCore.jar`.

## Co je implementováno ve zdrojovém kódu

135 hlavních příkazů včetně /servercore a 22 aliasů. Přesný seznam je v `src/main/resources/plugin.yml`. Každý příkaz lze spustit jako `/servercore <příkaz>` nebo `/servercore:<příkaz>` při konfliktu s jiným pluginem.

- Pohyb: `/fly [on|off] [hráč]`, `/fly [hráč]`, `/tfly <čas> [hráč]`, `/flyspeed <0–10|reset> [hráč]`, `/walkspeed <0–10|reset> [hráč]`, `/speed [fly|walk] <0–10|reset> [hráč]`. Hodnota 1 = výchozí rychlost, 10 = maximální API rychlost. Desetinná čísla jsou povolena s tečkou. Dočasné létání končí i odpojením. Fly off nezakazuje nativní Creative/Spectator létání. Trvalé uložení rychlostí je výchozí, ukládání létání je volitelné. Nekombinuj současně s jiným správcem létání.
- Hráči: `/heal`, `/feed`, `/god`, `/ungod`, `/ext`, `/repair` (předmět v ruce), `/clear`, `/ping`, `/pos`, `/glow`, `/kill`, `/freeze`, `/vanish` (základní skrytí přes Bukkit). Většina přijímá volitelný cíl; /freeze a /vanish přepínají stav.
- Režimy: `/gm <survival|creative|adventure|spectator> [hráč]`, `/gmc`, `/gms`, `/gma`, `/gmsp`; fungují číselné režimy 0–3.
- Teleportace: `/tp <cíl>` nebo `/tp <hráč> <cíl>`, `/tphere <hráč>`, `/tppos <x> <y> <z> [svět]`, `/back`, `/dback`, `/spawn [hráč]`, `/setspawn`, `/top`.
- Žádosti: `/tpa <hráč>`, `/tpahere <hráč>`, `/tpaccept`, `/tpdeny`, `/tpcancel`, `/tptoggle`. Jedna příchozí žádost na hráče, platnost v konfiguraci, zrušení čekajícího teleportu při pohybu nebo poškození. Cíl se uloží při přijetí žádosti. Bez klikacích tlačítek v této verzi.
- Domovy: `/home [název]`, `/homes`, `/sethome [název]`, `/delhome <název>`, `/renamehome <starý> <nový>`. Výchozí název `home`. Warpy: `/warp [název]`, `/warps`, `/setwarp <název>`, `/delwarp <název>`, `/renamewarp <starý> <nový>`.
- Svět: `/day`, `/night`, `/sun`, `/rain`, `/storm`, s volitelným názvem načteného světa.
- Inventář: `/workbench`, `/enderchest [hráč]`, `/trash`, `/hat` (jeden předmět z hlavní ruky, výměna s helmou). `/trash` nevratně odstraní vložené předměty po zavření GUI. /clear vymaže inventář po úspěšném vytvoření zálohy. /enderchest cizího online hráče umožní editaci jen s .others; offline zatím není podporován.
- Zprávy: `/msg <hráč> <text>`, `/reply <text>`, `/msgtoggle`, `/broadcast <text>`. `/kick <hráč> [důvod]` je původní trest z verze 0.1.0; další tresty viz 0.5.0.
- `/servercore help`, `/servercore version`, `/servercore reload` (reload config.yml a jazykových souborů, nikoli dat a pluginu).

## LuckPerms

Základní příkazy pro komunikaci, vlastní domovy, TPA a spawn jsou ve výchozím stavu povoleny hráčům, většina ostatních je jen pro OP. Změny oprávnění lze provést standardním LuckPerms.

Příklad pro skupinu VIP:
```
/lp group vip permission set servercore.command.fly true
/lp group vip permission set servercore.command.flyspeed true
/lp group vip permission set servercore.command.flyspeed.level.5 true
/lp group vip permission set servercore.command.walkspeed true
/lp group vip permission set servercore.command.walkspeed.level.3 true
/lp group vip permission set servercore.homes.10 true
/lp group vip permission set servercore.warp.spawn true
```
Hodnota `.level.5` povoluje rychlost nejvýše 5. `.unlimited` povoluje až 10. U `/speed` se použijí oprávnění `servercore.command.speed` a `servercore.command.speed.level.N`. Práce s jiným hráčem vyžaduje příslušné `.others`, kde je to relevantní. Přístup k jednotlivým warpům vyžaduje `servercore.warp.<název>` nebo `servercore.warp.all`. Administrátorský balík: `servercore.admin`. Při změnách oprávnění kontroluj i oprávnění jiných pluginů a vanilla příkazy.

## Konfigurace a omezení

Data domovů, warpů, spawnu a rychlostí se zapisují do `plugins/ServerCore/data.yml` podle UUID. Ukládání je zatím synchronní a vhodné spíše pro menší server; zápis používá dočasný soubor a atomické nahrazení, kde je podporováno. Zálohuj složku pluginu. Stav god, freeze, vanish, soukromých zpráv, TPA, back a dback je zatím jen v paměti a při odpojení se resetuje. Vanish neslibuje skrytí před všemi ostatními pluginy, pingem serveru ani zprávami o připojení. Bezpečné teleporty ve výchozím nastavení odmítají nebezpečné cíle a také nenačtené chunky, takže vzdálené domovy/warpy mohou být dočasně nedostupné. Nenahrazuje ochranu WorldGuard. Některé příkazy jsou jen pro hráče, ne pro konzoli. Plugin zatím nemá úplný audit, dynamické aliasy ani modulární vypínače. Zprávy jsou lokalizované ve čtyřech souborech a prefix je konfigurovatelný. Při souběhu s CMI či EssentialsX mohou vznikat konflikty příkazů a herních stavů.

## Testovací plán před nasazením

1. Po sestavení ověř, že plugin startuje bez chyb v konzoli. `/servercore version` musí vypsat 0.5.1.
2. V survival vyzkoušej fly, flyspeed 0/1/5/10/reset, walkspeed 1/5/10 a neplatné hodnoty -1, 11 a NaN. Vyzkoušej odpojení/restart a konfiguraci uložení.
3. Z běžného účtu zkontroluj odmítnutí administrátorských příkazů, `.others` a omezení `.level.N`. Ověř VIP oprávnění a konzoli.
4. Se dvěma hráči zkus TPA, odmítnutí, expiraci, pohyb, poškození, freeze, vanish a odpovědi v chatu. Zkontroluj, že nelze teleportovat na nebezpečný cíl.
5. Ulož několik domovů a warpů, restartuj server, zkus přejmenování, limit a oprávnění k warpu. Ověř zálohy dat. Zvlášť testuj nedostupný svět a nenačtené chunky.
6. /clear, /trash, /kill a úpravy cizích inventářů testuj výhradně s testovacími předměty a účty. Zkontroluj konflikty s dalšími pluginy.

## Další vývoj (neimplementováno nebo vyžaduje dopracování)

- Plné efekty všech typů enchantů nad 255; úplný CoreProtect-like audit a rollback truhel, explozí, WorldEdit a dalších změn včetně obnovy rollbacku.
- Přímá editace offline playerdata mimo serverový login (nyní podporována bezpečnější fronta), asynchronní databáze ostatních modulů, zátěžové a integrační testy, úplné zálohování světů a automatické obnovení.
- Pokročilé GUI editory, dynamické aliasy, modulární vypínače, rankup, plná možnost konfigurace všech výstupů, komplexní PlaceholderAPI integrace.
- Grafické prefixy, TAB a vlastní resource pack podle domluvy. Samostatné BlockSlashWorld, BlockSlashSecurity a BlockSlashAntiCheat později.
- Úplné porovnání s oficiálním seznamem CMI a doplnění zbývajících příkazů po modulech. Tato verze není plnohodnotná náhrada CMI ani CoreProtect.

Referenční API: https://www.spigotmc.org/wiki/spigot-maven/ a https://hub.spigotmc.org/javadocs/bukkit/ .
