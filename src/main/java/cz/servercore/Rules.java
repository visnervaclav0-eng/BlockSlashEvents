package cz.servercore;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Rules {
    private Rules() {}
    static float speed(double value, boolean flying) {
        if (!Double.isFinite(value) || value < 0 || value > 10) throw new IllegalArgumentException("Rychlost musí být 0–10.");
        double normal = flying ? 0.1 : 0.2;
        return (float)(value <= 1 ? value * normal : normal + (value - 1) * (1 - normal) / 9);
    }
    static long seconds(String input) {
        if (input.matches("[0-9]{1,9}")) return Long.parseLong(input);
        Matcher m = Pattern.compile("([0-9]{1,9})([smhdw])").matcher(input.toLowerCase(Locale.ROOT));
        long total = 0; int end = 0;
        while (m.find()) {
            if (m.start() != end) throw new IllegalArgumentException("Čas: např. 30s, 5m, 1h30m.");
            long unit = switch(m.group(2)) {case "s" -> 1; case "m" -> 60; case "h" -> 3600; case "d" -> 86400; default -> 604800;};
            total += Long.parseLong(m.group(1)) * unit; end = m.end();
        }
        if (end != input.length() || end == 0) throw new IllegalArgumentException("Čas: např. 30s, 5m, 1h30m.");
        return total;
    }
    static String name(String raw) {
        if (!raw.matches("[a-zA-Z0-9_-]{1,32}")) throw new IllegalArgumentException("Název: 1–32 znaků A–Z, 0–9, _ nebo -.");
        return raw.toLowerCase(Locale.ROOT);
    }
}
