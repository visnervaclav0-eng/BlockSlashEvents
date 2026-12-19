package cz.servercore;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public final class LocaleTest {
    public static void main(String[] args)throws Exception{
        Set<String> keys=null;
        for(String code:List.of("CZ","ENG","SK","ES")){
            Properties p=new Properties();try(var in=Files.newBufferedReader(Path.of("src/main/resources/messages_"+code+".properties"),StandardCharsets.UTF_8)){p.load(in);}
            if(keys==null)keys=p.stringPropertyNames();else if(!keys.equals(p.stringPropertyNames()))throw new AssertionError("Missing locale keys "+code);
            for(String key:keys)if(p.getProperty(key).isBlank())throw new AssertionError("Empty "+code+" "+key);
            if(!p.getProperty("eco.sent").contains("{2}")||!p.getProperty("language.current").contains("{0}"))throw new AssertionError("Missing substitutions");
            if(!p.getProperty(" hráče ").startsWith(" ")||!p.getProperty(" hráče ").endsWith(" "))throw new AssertionError("Lost spaces");
            if(code.equals("ENG")&&!p.getProperty("Létání ").equals("Flight "))throw new AssertionError("English flight message");
        }
        System.out.println("LocaleTest: OK ("+keys.size()+" keys × 4 languages)");
    }
}
