package ru.xmusya.antihack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * antihack — запрещает обычным игрокам админские/ванильные команды.
 * Кто имеет право antihack.bypass (по умолчанию op) — не ограничен.
 * Список команд и сообщение настраиваются в config.yml.
 */
public final class Antihack extends JavaPlugin implements Listener {

    private static final String BYPASS = "antihack.bypass";

    private boolean enabled;
    private String message;
    private final Set<String> blocked = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        int merged = ConfigMerge.merge(getDataFolder(), getResource("config.yml"));
        if (merged > 0) getLogger().info("config.yml: долито новых ключей — " + merged + " (копия .bak)");
        loadSettings();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("antihack включён. Запрещено команд: " + blocked.size()
                + (enabled ? "" : " (ВЫКЛЮЧЕН через config)"));
    }

    private void loadSettings() {
        reloadConfig();
        FileConfiguration c = getConfig();
        enabled = c.getBoolean("enabled", true);
        message = c.getString("message", "&cЭта команда недоступна.");
        blocked.clear();
        for (String s : c.getStringList("commands")) {
            if (s == null || s.isBlank()) continue;
            String name = s.trim().toLowerCase(Locale.ROOT);
            if (name.startsWith("/")) name = name.substring(1);
            int colon = name.indexOf(':');
            if (colon >= 0) name = name.substring(colon + 1); // namespace:cmd -> cmd
            blocked.add(name);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!enabled) return;
        String m = e.getMessage();
        if (m.isEmpty() || m.charAt(0) != '/') return;
        String s = m.substring(1).trim();
        if (s.isEmpty()) return;
        int sp = s.indexOf(' ');
        String name = (sp < 0 ? s : s.substring(0, sp)).toLowerCase(Locale.ROOT);
        int colon = name.indexOf(':');
        if (colon >= 0) name = name.substring(colon + 1);
        if (!blocked.contains(name)) return;

        Player p = e.getPlayer();
        if (p.hasPermission(BYPASS)) return; // разрешённая группа

        e.setCancelled(true);
        if (message != null && !message.isEmpty()) {
            Component msg = LegacyComponentSerializer.legacyAmpersand().deserialize(message);
            p.sendMessage(msg);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            loadSettings();
            sender.sendMessage("[antihack] Конфиг перезагружен. Запрещено команд: " + blocked.size());
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("list")) {
            sender.sendMessage("[antihack] Запрещены: " + String.join(", ", new java.util.TreeSet<>(blocked)));
            return true;
        }
        sender.sendMessage("[antihack] /antihack reload | list");
        return true;
    }
}