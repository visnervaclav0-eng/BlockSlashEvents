package cz.servercore;

import java.util.*;

final class PriorityRules {
    private static final Set<String> RESERVED=Set.of("priority","servercore");
    private PriorityRules(){}
    static String label(String value){
        String lower=value.toLowerCase(Locale.ROOT);
        if(!lower.matches("[a-z0-9_-]{1,64}"))throw new IllegalArgumentException("priority.label");
        return lower;
    }
    static String source(String value){
        String input=value.startsWith("/")?value.substring(1):value;
        String key=label(input);
        if(RESERVED.contains(key))throw new IllegalArgumentException("priority.reserved");
        return key;
    }
    static String target(String raw){
        String[] parts=raw.split(":",-1);
        if(parts.length!=2)throw new IllegalArgumentException("priority.label");
        return label(parts[0])+":"+label(parts[1]);
    }
    static Map<String,String> mappings(String plugin,String[] commands){
        String namespace=label(plugin);
        Map<String,String> result=new LinkedHashMap<>();
        for(String arg:commands)for(String spec:arg.split(",",-1)){
            String[] parts=spec.split("=",-1);
            if(parts.length>2)throw new IllegalArgumentException("priority.label");
            String from=source(parts[0]);
            String to=parts.length==2?label(parts[1]):from;
            String value=namespace+":"+to;
            if(result.putIfAbsent(from,value)!=null&&!result.get(from).equals(value))throw new IllegalArgumentException("priority.duplicate");
        }
        if(result.isEmpty()||result.size()>100)throw new IllegalArgumentException("priority.usage");
        return result;
    }
    static Set<String> resetSources(String[] commands){
        Set<String> result=new LinkedHashSet<>();
        for(String arg:commands)for(String spec:arg.split(",",-1))result.add(source(spec));
        return result;
    }
    record Route(String target,String rewritten){}
    static Route route(String input,Map<String,String> priorities){
        int start=input.startsWith("/")?1:0;
        int end=start;
        while(end<input.length()&&!Character.isWhitespace(input.charAt(end)))end++;
        if(end==start)return null;
        String root=input.substring(start,end).toLowerCase(Locale.ROOT);
        // Explicit namespace is always an escape hatch; never rewrite arguments.
        if(root.indexOf(':')>=0||RESERVED.contains(root))return null;
        String target=priorities.get(root);
        return target==null?null:new Route(target,input.substring(0,start)+target+input.substring(end));
    }
}
