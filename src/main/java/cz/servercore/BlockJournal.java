package cz.servercore;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class BlockJournal {
    record Position(UUID world,int x,int y,int z){}
    record Entry(long id,long time,UUID actor,String name,Position pos,String action,String before,String after,boolean eligible) {
        String encode(){return String.join("\t",Long.toString(id),Long.toString(time),actor.toString(),name,pos.world.toString(),Integer.toString(pos.x),Integer.toString(pos.y),Integer.toString(pos.z),action,before,after,Boolean.toString(eligible));}
        static Entry decode(String line){String[] s=line.split("\t",-1);if(s.length!=12)throw new IllegalArgumentException("Invalid block record");return new Entry(Long.parseLong(s[0]),Long.parseLong(s[1]),UUID.fromString(s[2]),s[3],new Position(UUID.fromString(s[4]),Integer.parseInt(s[5]),Integer.parseInt(s[6]),Integer.parseInt(s[7])),s[8],s[9],s[10],Boolean.parseBoolean(s[11]));}
    }
    private final Path file;private final int limit;
    private final Deque<Entry> history=new ArrayDeque<>();
    private final Map<Position,Entry> latest=new HashMap<>();
    private long sequence;
    BlockJournal(Path file,int limit)throws IOException{
        this.file=file;this.limit=limit;
        if(Files.exists(file))try(BufferedReader reader=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
            String line;while((line=reader.readLine())!=null){if(line.isBlank())continue;try{Entry e=Entry.decode(line);if(e.id<=sequence)throw new IllegalArgumentException("Sequence");sequence=e.id;remember(e);}catch(RuntimeException ex){throw new IOException("Invalid history record; preserve the journal for recovery",ex);}}
        }
    }
    private void remember(Entry e){history.addLast(e);latest.put(e.pos,e);while(history.size()>limit){Entry old=history.removeFirst();if(latest.get(old.pos)==old)latest.remove(old.pos);}}
    Entry append(long time,UUID actor,String name,Position pos,String action,String before,String after,boolean eligible)throws IOException{
        Entry e=new Entry(sequence+1,time,actor,name,pos,action,before,after,eligible);
        // Flush each accepted record; no world edit is attempted after a failed rollback write.
        Files.createDirectories(file.toAbsolutePath().getParent());Files.writeString(file,e.encode()+"\n",StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        sequence=e.id;remember(e);return e;
    }
    boolean latest(Entry e){return latest.get(e.pos)==e;}
    List<Entry> at(Position pos){List<Entry> out=new ArrayList<>();var it=history.descendingIterator();while(it.hasNext()&&out.size()<10){Entry e=it.next();if(e.pos.equals(pos))out.add(e);}return out;}
    List<Entry> query(Position origin,int radius,long since,String who,boolean rollback,int max){
        List<Entry> out=new ArrayList<>();long r2=(long)radius*radius;var it=history.descendingIterator();
        while(it.hasNext()&&out.size()<max){Entry e=it.next();if(e.time<since||!e.pos.world.equals(origin.world)||(!who.equals("*")&&!e.name.equalsIgnoreCase(who)&&!e.actor.toString().equalsIgnoreCase(who)))continue;
            long dx=(long)e.pos.x-origin.x,dy=(long)e.pos.y-origin.y,dz=(long)e.pos.z-origin.z;if(Math.abs(dx)>radius||Math.abs(dy)>radius||Math.abs(dz)>radius||dx*dx+dy*dy+dz*dz>r2)continue;
            if(rollback&&(!e.eligible||!latest(e)||!Set.of("PLACE","BREAK").contains(e.action)))continue;out.add(e);
        }return out;
    }
    int size(){return history.size();}
}
