package ru.xmusya.thevoid;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * thevoid — измерение the_void за незер-порталами в Аду, построенными
 * дальше границы оверворлда.
 *
 * Мир (плагин создаёт сам): плоская стеклянная решётка, всегда ночь,
 * без мобов, режим adventure. Портал из the_void в Ад — один, рамка 4x5;
 * если он вне поля зрения игрока — блоки реально убраны (зайти нельзя).
 * Опасность: дальше 50 блоков от портала — Темнота, дальше 55 — смерть
 * (выход через респавн). Случайные координаты: игрока и портал сдвигает
 * на общий случайный офсет каждые N тиков — визуально ничего не двигается
 * (решётка однородная), F3 меняется, ходьба к выходу сохраняется.
 */
public final class TheVoid extends JavaPlugin implements Listener, CommandExecutor {
    private static final String PREFIX = ChatColor.DARK_PURPLE + "[thevoid]" + ChatColor.GRAY + " ";

    private boolean enabled;
    private String worldName;
    private int border;
    private double returnX;
    private double returnY;
    private double returnZ;
    private int glassLayers;
    private double dangerDist;
    private double deathDist;
    private boolean randomEnabled;
    private int randomInterval;
    private int randomRange;

    /** База портала (anchor): левый нижний угол рамки, нижний ряд = пол. */
    private int ax;
    private int ay;
    private int az;

    private World voidWorld;
    private VoidPortal portal;
    private NamespacedKey prevGmKey;

    private BukkitTask randomTask;
    private BukkitTask viewTask;
    private BukkitTask dangerTask;
    private BukkitTask detectTask;

    private final Random rng = new Random();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        int merged = ConfigMerge.merge(getDataFolder(), getResource("config.yml"));
        if (merged > 0) getLogger().info("config.yml: долито новых ключей — " + merged + " (копия в config.yml.bak)");
        prevGmKey = new NamespacedKey(this, "prev_gm");
        loadSettings();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("thevoid").setExecutor(this);

        if (enabled) bootstrap();
        getLogger().info("thevoid " + getDescription().getVersion() + ": "
                + (enabled ? "мир " + worldName + ", border " + border + ", danger " + dangerDist + "/" + deathDist
                + ", random-coords " + (randomEnabled ? randomInterval + "т ±" + randomRange : "выкл")
                : "выключен в конфиге"));
    }

    @Override
    public void onDisable() {
        stopTasks();
        if (portal != null) portal.place(); // рамки должны вернуться
    }

    /** Создание мира, портала и запуск задач (при старте и при включении через reload). */
    private void bootstrap() {
        if (voidWorld == null) setupWorld();
        if (portal != null) portal.place();
        startTasks();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getWorld().equals(voidWorld)) {
                enterVoid(p, false);
                portal.place();
            }
        }
    }

    // ── конфиг ─────────────────────────────────────────────────────────

    private void loadSettings() {
        reloadConfig();
        var c = getConfig();

        enabled = c.getBoolean("enabled", true);
        String newName = c.getString("world-name", "the_void");
        if (voidWorld != null && newName != null && !newName.equals(worldName))
            getLogger().warning("world-name изменён — мир пересоздастся только при перезапуске.");
        worldName = (newName == null || newName.isBlank()) ? "the_void" : newName;
        border = Math.max(0, c.getInt("border", 3700));
        returnX = c.getDouble("return-nether.x", 0);
        returnY = c.getDouble("return-nether.y", 64);
        returnZ = c.getDouble("return-nether.z", 0);
        int newLayers = Math.max(1, c.getInt("glass-layers", 50));
        if (glassLayers != 0 && newLayers != glassLayers)
            getLogger().warning("glass-layers изменён — решётка перегенерируется только для новых чанков.");
        glassLayers = newLayers;
        dangerDist = c.getDouble("danger.distance", 50);
        deathDist = c.getDouble("danger.death-distance", 55);
        randomEnabled = c.getBoolean("random-coords.enabled", true);
        randomInterval = Math.max(1, c.getInt("random-coords.interval-ticks", 3));
        randomRange = Math.max(0, c.getInt("random-coords.range", 512));

        ax = 0;
        az = 0;
        ay = 2 * glassLayers - 2; // верхний слой стекла — пол, на нём стоит рамка
    }

    private void setupWorld() {
        voidWorld = new WorldCreator(worldName)
                .environment(World.Environment.NORMAL)
                .generator(new GlassGenerator(glassLayers, ax + 2.0, ay + 1, az + 3.5))
                .createWorld();
        if (voidWorld == null) {
            getLogger().severe("Не удалось создать мир " + worldName + " — thevoid выключен.");
            enabled = false;
            return;
        }

        // всегда ночь, без мобов и погоды
        voidWorld.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        voidWorld.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        voidWorld.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        voidWorld.setGameRule(GameRule.DO_INSOMNIA, false);
        voidWorld.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        voidWorld.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        voidWorld.setGameRule(GameRule.DISABLE_RAIDS, true);
        voidWorld.setGameRule(GameRule.MOB_GRIEFING, false);
        voidWorld.setTime(18000);
        voidWorld.setStorm(false);
        voidWorld.setThundering(false);
        voidWorld.setSpawnLocation(ax + 2, ay + 1, az + 3);

        portal = new VoidPortal(voidWorld, ax, ay, az);
        buildReturnPortal();
    }

    /** Невыжженный обсидианный кадр в Аду — куда прибывает игрок из the_void. */
    private void buildReturnPortal() {
        World nether = netherWorld();
        if (nether == null) {
            getLogger().warning("Мир Ада не найден — return-портал не построен (return-nether).");
            return;
        }
        int rx = (int) returnX - 2; // arrival x = rx + 2 = (int) returnX
        int ry = (int) returnY;
        int rz = (int) returnZ;
        for (int i = 0; i < VoidPortal.FRAME_W; i++) {
            for (int j = -1; j <= 3; j++) {
                boolean inner = i >= 1 && i <= 2 && j >= 0 && j <= 2;
                nether.getBlockAt(rx + i, ry + j, rz).setType(inner ? Material.AIR : Material.OBSIDIAN, false);
            }
        }
        // площадка и проход, чтобы выйти из кадра в любом террейне
        for (int i = 1; i <= 2; i++) {
            for (int d = 1; d <= 2; d++) {
                nether.getBlockAt(rx + i, ry - 1, rz + d).setType(Material.OBSIDIAN, false);
                nether.getBlockAt(rx + i, ry, rz + d).setType(Material.AIR, false);
                nether.getBlockAt(rx + i, ry + 1, rz + d).setType(Material.AIR, false);
            }
        }
        getLogger().info("Return-портал в Аду построен у " + (rx + 2) + " " + ry + " " + (rz + 0.5));
    }

    private World netherWorld() {
        for (World w : Bukkit.getWorlds())
            if (w.getEnvironment() == World.Environment.NETHER) return w;
        return null;
    }

    /** Точка прибытия в the_void — перед порталом, лицом к нему. */
    private Location voidArrival() {
        int bx = portal != null ? portal.baseX() : ax;
        int bz = portal != null ? portal.baseZ() : az;
        return new Location(voidWorld, bx + 2.0, ay + 1, bz + 3.5, 180f, 0f);
    }

    /** Точка прибытия в Ад (внутри return-кадра). */
    private Location returnNetherLoc() {
        World nether = netherWorld();
        if (nether == null) return null;
        return new Location(nether, (int) returnX, returnY, (int) returnZ + 0.5);
    }

    private List<Player> playersInVoid() {
        List<Player> out = new ArrayList<>();
        if (voidWorld != null) out.addAll(voidWorld.getPlayers());
        return out;
    }

    // ── задачи ─────────────────────────────────────────────────────────

    private void startTasks() {
        if (randomTask == null && randomEnabled) {
            randomTask = new BukkitRunnable() {
                @Override public void run() { shuffleCoords(); }
            }.runTaskTimer(this, randomInterval, randomInterval);
        }
        if (viewTask == null) {
            viewTask = new BukkitRunnable() {
                @Override public void run() { updateVisibility(); }
            }.runTaskTimer(this, 5L, 5L);
        }
        if (dangerTask == null) {
            dangerTask = new BukkitRunnable() {
                @Override public void run() { tickDanger(); }
            }.runTaskTimer(this, 5L, 5L);
        }
        if (detectTask == null) {
            detectTask = new BukkitRunnable() {
                @Override public void run() { detectEntry(); }
            }.runTaskTimer(this, 2L, 2L);
        }
    }

    private void stopTasks() {
        if (randomTask != null) { randomTask.cancel(); randomTask = null; }
        if (viewTask != null) { viewTask.cancel(); viewTask = null; }
        if (dangerTask != null) { dangerTask.cancel(); dangerTask = null; }
        if (detectTask != null) { detectTask.cancel(); detectTask = null; }
    }

    /** Случайные координаты: игрока И портал сдвигаем на общий офсет. */
    private void shuffleCoords() {
        if (!enabled || portal == null || voidWorld == null) return;
        List<Player> inside = playersInVoid();
        if (inside.isEmpty()) return; // никого — двигать некого, портал стоит

        int dx = rng.nextInt(2 * randomRange + 1) - randomRange;
        int dz = rng.nextInt(2 * randomRange + 1) - randomRange;
        if (dx == 0 && dz == 0) return;

        int oldBx = portal.baseX();
        int oldBz = portal.baseZ();
        int by = portal.baseY();

        // 1) запоминаем смещение игроков относительно портала
        double[][] walks = new double[inside.size()][3];
        for (int i = 0; i < inside.size(); i++) {
            Location l = inside.get(i).getLocation();
            walks[i][0] = l.getX() - oldBx;
            walks[i][1] = l.getY() - by;
            walks[i][2] = l.getZ() - oldBz;
        }

        // 2) двигаем портал (только если он сейчас стоит)
        boolean wasPlaced = portal.isPlaced();
        if (wasPlaced) portal.remove();
        portal.setOffset(portal.offX() + dx, portal.offZ() + dz);
        if (wasPlaced) portal.place();

        // 3) двигаем игроков туда же — относительные расстояния сохраняются
        int nbx = portal.baseX();
        int nbz = portal.baseZ();
        for (int i = 0; i < inside.size(); i++) {
            Player p = inside.get(i);
            if (!p.isOnline() || !p.getWorld().equals(voidWorld)) continue;
            p.teleport(new Location(voidWorld, nbx + walks[i][0], by + walks[i][1], nbz + walks[i][2]));
        }
    }

    /** Рамки пропадают, если портал вышел из поля зрения (реальные блоки). */
    private void updateVisibility() {
        if (!enabled || portal == null || voidWorld == null) return;
        List<Player> inside = playersInVoid();
        if (inside.isEmpty()) {
            portal.place(); // в измерении никого — ставим обратно
            return;
        }
        Location center = portal.center();
        Vector toPortal = center.toVector();
        boolean seen = false;
        for (Player p : inside) {
            Location eye = p.getEyeLocation();
            Vector dir = toPortal.clone().subtract(eye.toVector());
            if (dir.lengthSquared() < 1.0e-6) { seen = true; break; }
            dir.normalize();
            if (dir.dot(eye.getDirection()) > 0.0) { seen = true; break; }
        }
        if (seen) portal.place();
        else portal.remove();
    }

    /** Дальше порога — Темнота, ещё дальше — смерть (выход через респавн). */
    private void tickDanger() {
        if (!enabled || portal == null || voidWorld == null) return;
        double cx = portal.baseX() + 2.0;
        double cz = portal.baseZ() + 0.5;
        for (Player p : playersInVoid()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            double d = Math.hypot(p.getX() - cx, p.getZ() - cz);
            if (d > deathDist) {
                p.setHealth(0.0);
            } else if (d > dangerDist) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 40, 0, true, false, false));
                p.sendActionBar(Component.text(ChatColor.DARK_GRAY + "Ты уходишь всё дальше..."));
            }
        }
    }

    /** Вход в портал (только когда рамка стоит) → возврат в Ад. */
    private void detectEntry() {
        if (!enabled || portal == null || !portal.isPlaced() || voidWorld == null) return;
        Location ret = returnNetherLoc();
        if (ret == null) return;
        for (Player p : playersInVoid()) {
            if (portal.containsFeet(p.getLocation())) {
                p.teleport(ret);
                break; // по одному за тик
            }
        }
    }

    // ── события ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (!enabled || voidWorld == null) return;
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) return;
        World from = e.getFrom().getWorld();
        if (from == null) return;

        if (from.equals(voidWorld)) {
            // выход из the_void обратно в Ад
            Location ret = returnNetherLoc();
            if (ret != null) {
                e.setTo(ret);
                e.setSearchRadius(0);
                e.setCanCreatePortal(false);
            }
            return;
        }

        if (from.getEnvironment() == World.Environment.NETHER) {
            Location to = e.getTo();
            if (to == null || to.getWorld() == null) return;
            if (to.getWorld().getEnvironment() != World.Environment.NORMAL) return;
            // точка назначения в оверворлде за границей → в the_void
            if (Math.hypot(to.getX(), to.getZ()) > border) {
                e.setTo(voidArrival());
                e.setSearchRadius(0);
                e.setCanCreatePortal(false);
            }
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        if (portal == null || voidWorld == null) return;
        Player p = e.getPlayer();
        if (p.getWorld().equals(voidWorld)) {
            enterVoid(p, true);
        } else if (e.getFrom().equals(voidWorld)) {
            leaveVoid(p);
            portal.place(); // игрок ушёл из измерения — ставим рамки обратно
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (portal == null || voidWorld == null) return;
        Player p = e.getPlayer();
        if (p.getWorld().equals(voidWorld)) {
            enterVoid(p, false);
            portal.place();
        }
    }

    private void enterVoid(Player p, boolean hint) {
        PersistentDataContainer c = p.getPersistentDataContainer();
        if (c.get(prevGmKey, PersistentDataType.STRING) == null)
            c.set(prevGmKey, PersistentDataType.STRING, p.getGameMode().name());
        p.setGameMode(GameMode.ADVENTURE);
        if (hint) p.sendActionBar(Component.text(
                ChatColor.DARK_PURPLE + "the_void" + ChatColor.GRAY + ": портал за спиной. "
                        + ChatColor.DARK_GRAY + "Дальше 50 блоков — темнота, ещё дальше — смерть."));
    }

    private void leaveVoid(Player p) {
        PersistentDataContainer c = p.getPersistentDataContainer();
        String prev = c.get(prevGmKey, PersistentDataType.STRING);
        if (prev != null) {
            try {
                p.setGameMode(GameMode.valueOf(prev));
            } catch (IllegalArgumentException ignored) {
                // неизвестный режим из старой версии — оставляем как есть
            }
            c.remove(prevGmKey);
        }
    }

    // ── команда /thevoid ───────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("thevoid")) return false;
        if (!sender.hasPermission("thevoid.admin")) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Нет прав.");
            return true;
        }
        if (args.length == 0) {
            usage(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                loadSettings();
                if (enabled) bootstrap();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Конфиг перезагружен. Мир: "
                        + (voidWorld != null ? voidWorld.getName() : "—")
                        + ", border " + border + ", danger " + dangerDist + "/" + deathDist
                        + ", random " + (randomEnabled ? randomInterval + "т ±" + randomRange : "выкл"));
            }
            case "tp" -> {
                if (voidWorld == null) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Мир ещё не создан.");
                    return true;
                }
                Player target;
                if (args.length > 1) {
                    target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        sender.sendMessage(PREFIX + ChatColor.RED + "Игрок " + args[1] + " не в сети.");
                        return true;
                    }
                } else if (sender instanceof Player p) {
                    target = p;
                } else {
                    sender.sendMessage(PREFIX + "Использование: /thevoid tp <игрок>");
                    return true;
                }
                target.teleport(voidArrival());
                enterVoid(target, true);
                sender.sendMessage(PREFIX + ChatColor.GREEN + target.getName() + " → " + worldName);
            }
            case "pos" -> {
                if (portal == null) {
                    sender.sendMessage(PREFIX + "Мир ещё не создан.");
                    return true;
                }
                sender.sendMessage(PREFIX + "портал: base=" + portal.baseX() + " " + portal.baseY() + " "
                        + portal.baseZ() + ", offset=" + portal.offX() + "/" + portal.offZ()
                        + ", стоит=" + portal.isPlaced()
                        + ", игроков в void=" + playersInVoid().size()
                        + ", border=" + border);
            }
            default -> usage(sender);
        }
        return true;
    }

    private void usage(CommandSender sender) {
        sender.sendMessage(PREFIX + "/thevoid reload | tp [игрок] | pos");
    }
}
