package cz.servercore;

import java.util.Collection;
import java.util.Locale;

final class CommandVisibility {
    private CommandVisibility(){}
    static boolean parse(String raw){
        return switch(raw.toLowerCase(Locale.ROOT)){
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("domain.usage");
        };
    }
    // Only the root labels sent to the client are changed. Do not alter the
    // CommandMap, permissions, argument suggestions, or execution events.
    static void filter(Collection<String> rootLabels,boolean showDomain){
        if(!showDomain)rootLabels.removeIf(label->label.indexOf(':')>=0);
    }
}
