package cz.servercore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

final class Store {
    final YamlConfiguration data = new YamlConfiguration();
    private final Path file;
    Store(Path file) throws Exception {
        this.file=file;
        if (Files.exists(file)) data.load(file.toFile());
    }
    void save() throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(), "servercore-", ".tmp");
        try {
            data.save(tmp.toFile());
            try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
    void putLocation(String key, Location loc) {
        data.set(key+".world",loc.getWorld().getUID().toString());
        data.set(key+".x",loc.getX()); data.set(key+".y",loc.getY()); data.set(key+".z",loc.getZ());
        data.set(key+".yaw",loc.getYaw()); data.set(key+".pitch",loc.getPitch());
    }
    Location location(String key) {
        String id=data.getString(key+".world"); if(id==null)return null;
        World world;
        try { world=Bukkit.getWorld(UUID.fromString(id)); } catch(IllegalArgumentException ex){return null;}
        if(world==null)return null;
        return new Location(world,data.getDouble(key+".x"),data.getDouble(key+".y"),data.getDouble(key+".z"),(float)data.getDouble(key+".yaw"),(float)data.getDouble(key+".pitch"));
    }
    Set<String> keys(String path) { var s=data.getConfigurationSection(path); return s==null?Set.of():new TreeSet<>(s.getKeys(false)); }
}
