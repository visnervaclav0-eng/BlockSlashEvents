package cz.servercore;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Messages {
    static final List<String> LANGUAGES=List.of("ENG","CZ","SK","ES");
    private final ServerCore plugin;
    private volatile Map<String,Properties> bundles=Map.of();
    private volatile String language="CZ";
    Messages(ServerCore plugin){this.plugin=plugin;}
    void reload() throws IOException {
        Map<String,Properties> loaded=new HashMap<>();
        for(String code:LANGUAGES){String name="messages_"+code+".properties";Properties p=new Properties();try(var in=plugin.getResource(name)){if(in==null)throw new IOException("Missing "+name);p.load(new InputStreamReader(in,StandardCharsets.UTF_8));}
            Path path=plugin.getDataFolder().toPath().resolve(name);if(!Files.exists(path))plugin.saveResource(name,false);try(var r=Files.newBufferedReader(path,StandardCharsets.UTF_8)){p.load(r);}loaded.put(code,p);}
        bundles=Map.copyOf(loaded);String selected=plugin.getConfig().getString("primary-language","CZ").toUpperCase(Locale.ROOT);language=LANGUAGES.contains(selected)?selected:"CZ";
    }
    String current(){return language;}
    void select(String code){language=code;}
    String text(String key){return bundles.getOrDefault(language,new Properties()).getProperty(key,bundles.getOrDefault("CZ",new Properties()).getProperty(key,key));}
}
