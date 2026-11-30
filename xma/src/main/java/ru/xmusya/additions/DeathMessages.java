package ru.xmusya.additions;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Кастомные сообщения о смерти. Читает списки из plugins/xma/death-messages.txt
 * и death-messages-mobs.txt (копируются из ресурсов при первом запуске).
 * Категории определяются по заголовкам; сообщение выбирается по причине смерти
 * и/или мобу-убийце. Плейсхолдеры: %player%, %mob%, %killer%.
 */
public final class DeathMessages {

    private static final Pattern NUM = Pattern.compile("^\\s*\\d+[\\.\\)\\:]\\s*");

    private final JavaPlugin plugin;
    private final Random rng = new Random();
    private final Map<String, List<String>> general = new HashMap<>(); // fall/lava/.../pvp
    private final Map<String, List<String>> mob = new HashMap<>();      // creeper/zombie/...
    private final List<String> all = new ArrayList<>();
    private boolean ready;

    public DeathMessages(JavaPlugin plugin) { this.plugin = plugin; }

    public void load() {
        general.clear(); mob.clear(); all.clear();
        File folder = plugin.getDataFolder();
        plugin.saveResource("death-messages.txt", false);
        plugin.saveResource("death-messages-mobs.txt", false);
        parse(new File(folder, "death-messages.txt"), false);
        parse(new File(folder, "death-messages-mobs.txt"), true);
        ready = !all.isEmpty();
        plugin.getLogger().info("death-messages: загружено " + all.size() + " сообщений.");
    }

    private void parse(File f, boolean mobFile) {
        if (!f.exists()) return;
        List<String> lines;
        try { lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8); }
        catch (IOException e) { return; }
        String cat = "mob";
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.contains("%player%")) {
                String msg = NUM.matcher(line).replaceFirst("").trim();
                if (msg.isEmpty()) continue;
                general.computeIfAbsent(cat, k -> new ArrayList<>()).add(msg);
                all.add(msg);
            } else {
                cat = classify(line, mobFile);
            }
        }
    }

    /** Заголовок → ключ категории. */
    private String classify(String header, boolean mobFile) {
        String h = header.toLowerCase(Locale.ROOT);
        if (h.contains("fall")) return "fall";
        if (h.contains("lava") || h.contains("fire")) return "lava";
        if (h.contains("creeper") && !mobFile) return "explosion";
        if (h.contains("explos")) return "explosion";
        if (h.contains("water") || h.contains("nature") || h.contains("suffoc")) return "nature";
        if (h.contains("void") || h.contains("pearl") || h.contains("weird")) return "void";
        if (h.contains("pvp") || h.contains("player")) return "pvp";
        if (h.contains("mob") || h.contains("boss")) return "mob";
        // моб-специфичные (только из mob-файла)
        if (h.contains("creeper")) return "mob:creeper";
        if (h.contains("zombie")) return "mob:zombie";
        if (h.contains("skeleton") || h.contains("stray")) return "mob:skeleton";
        if (h.contains("enderman") || h.contains("shulker")) return "mob:enderman";
        if (h.contains("warden")) return "mob:warden";
        if (h.contains("blaze") || h.contains("ghast") || h.contains("hoglin")) return "mob:blaze";
        if (h.contains("piglin")) return "mob:piglin";
        if (h.contains("guardian") || h.contains("drowned")) return "mob:guardian";
        if (h.contains("illager") || h.contains("witch") || h.contains("ravager") || h.contains("vindicator")) return "mob:illager";
        if (h.contains("spider") || h.contains("silverfish") || h.contains("vex")) return "mob:spider";
        return "mob";
    }

    /** Возвращает готовое сообщение или null. */
    public String pick(Player victim, DamageSource ds) {
        if (!ready) return null;
        String key = chooseKey(victim, ds);
        List<String> pool = general.get(key);
        if (pool == null || pool.isEmpty()) pool = general.get("mob");
        if (pool == null || pool.isEmpty()) pool = all;
        if (pool.isEmpty()) return null;
        String msg = pool.get(rng.nextInt(pool.size()));

        String player = nullToEmpty(victim.getName());
        String mob = "%mob%", killer = "%killer%";
        Entity direct = ds.getDirectEntity();
        Entity causing = ds.getCausingEntity();
        if (causing != null && !causing.equals(victim)) {
            mob = nullToEmpty(causing.getName());
            if (causing instanceof Player) killer = nullToEmpty(causing.getName());
        } else if (direct != null && !direct.equals(victim)) {
            mob = nullToEmpty(direct.getName());
        }
        return msg.replace("%player%", player).replace("%mob%", mob).replace("%killer%", killer);
    }

    private String chooseKey(Player victim, DamageSource ds) {
        Entity causing = ds.getCausingEntity();
        if (causing instanceof Player && !causing.equals(victim)) return "pvp";
        if (causing != null && !causing.equals(victim) && !(causing instanceof Player)) {
            String g = mobGroup(causing);
            String mk = "mob:" + g;
            if (general.containsKey(mk)) return mk;
            return "mob";
        }
        DamageType t = ds.getDamageType();
        String d = t == null ? "" : t.getKey().getKey().toLowerCase(Locale.ROOT);
        if (d.contains("fall")) return "fall";
        if (d.contains("lava") || d.contains("fire") || d.contains("hot") || d.contains("magma") || d.contains("campfire")) return "lava";
        if (d.contains("explos") || d.contains("tnt") || d.contains("bed") || d.contains("anchor") || d.contains("crystal")) return "explosion";
        if (d.contains("drown") || d.contains("freeze") || d.contains("starve") || d.contains("cactus")
                || d.contains("berry") || d.contains("lightning") || d.contains("wall") || d.contains("cramming")
                || d.contains("dry")) return "nature";
        if (d.contains("void") || d.contains("out_of") || d.contains("anvil") || d.contains("falling")
                || d.contains("dripstone") || d.contains("stalac") || d.contains("border") || d.contains("kill")
                || d.contains("pearl")) return "void";
        return "mob";
    }

    private String mobGroup(Entity e) {
        String n = e.getType().name().toLowerCase(Locale.ROOT);
        if (n.contains("creeper")) return "creeper";
        if (n.contains("zombie") && !n.contains("pig")) return "zombie";
        if (n.contains("skeleton") || n.contains("stray")) return "skeleton";
        if (n.contains("enderman") || n.contains("shulker")) return "enderman";
        if (n.contains("warden")) return "warden";
        if (n.contains("blaze") || n.contains("ghast") || n.contains("hoglin")) return "blaze";
        if (n.contains("piglin")) return "piglin";
        if (n.contains("guardian") || n.contains("drowned")) return "guardian";
        if (n.contains("vindicator") || n.contains("evoker") || n.contains("pillager")
                || n.contains("illusioner") || n.contains("witch") || n.contains("ravager")) return "illager";
        if (n.contains("spider") || n.contains("silverfish") || n.contains("vex")) return "spider";
        return "mob";
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}