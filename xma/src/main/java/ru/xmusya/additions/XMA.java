package ru.xmusya.additions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Hopper;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * xma (xmusya-additions) — «vanilla+» ускорения для Paper/Leaf 26.3.
 *
 * Ускоряет: печки/доменную/коптильню, зельеварку, хопперы, рыбалку, рост
 * шерсти овец, рост детёнышей, рост растений (randomTickSpeed) и бартер
 * пиглинов (мгновенный). Всё конфигурируется в config.yml и ограничено
 * списком миров.
 */
public final class XMA extends JavaPlugin implements Listener {

    // ── настройки (из конфига) ──────────────────────────────────────────
    private Set<String> worldFilter = new HashSet<>(); // пусто = все миры

    private boolean furnacesEnabled;
    private double furnacesMult;

    private boolean brewingEnabled;
    private double brewingMult;
    private int brewScanInterval;

    private boolean hoppersEnabled;
    private int hopperCooldown;
    private int hopperScanInterval;
    private int hopperScanRadius;

    private boolean fishingEnabled;
    private double fishingMult;

    private boolean sheepEnabled;
    private int sheepRegrowTicks;

    private boolean babiesEnabled;
    private int babyInterval;
    private int babyAgeStep;

    private boolean cropsEnabled;
    private int randomTickSpeed;

    private boolean barterEnabled;
    private double barterPlayerRadius;
    private final List<Outcome> outcomes = new ArrayList<>();
    private final Random rng = new Random();

    private boolean botsEnabled;
    private String botTag;
    private double botRadius;
    private int botDelayTicks;
    private boolean botKillOnSpawn;
    private boolean botKillOnEnter;
    private boolean llamaNoLeather;
    private boolean ironGolemNoPoppy;
    private double ironGolemPoppyChance;
    /** UUID торговца → момент (мс), когда впервые попал в радиус бота. */
    private final Map<UUID, Long> botTraderSeen = new HashMap<>();

    private boolean minecartsEnabled;
    private double minecartBase;
    private double minecartAdd;
    private double minecartMaxSpeed;
    /** UUID вагонетки → [lastX, lastZ, накопленные блоки]. */
    private final Map<UUID, double[]> minecartState = new HashMap<>();

    private boolean antihackEnabled;
    private String antihackMessage;
    private final Set<String> blockedCommands = new HashSet<>();

    private boolean deathMessagesEnabled;
    private final DeathMessages deathMessages = new DeathMessages(this);

    private boolean bedrockTntEnabled;

    private boolean boneMealEnabled;
    private boolean boneMealCaneEnabled;
    private int caneMin;
    private int caneMax;
    private boolean boneMealCactusEnabled;
    private int cactusMin;
    private int cactusMax;
    private boolean boneMealStemsEnabled;
    private int stemMinUses;
    private int stemMaxUses;

    private boolean fortuneAxeEnabled;
    private double fortuneChancePerLevel;
    private int fortuneMinMult;
    private int fortuneMaxMult;
    private boolean unstripEnabled;
    private boolean craftingEnabled;
    private int sandstoneOutput;
    private int trapdoorOutput;
    /** Блоки, поставленные игроками (антидюп для Удачи на топоре): ключ — blockKey. */
    private final Set<String> placedBlocks = new HashSet<>();
    private File placedFile;
    /** Стебель (ключ: worldUID|x|y|z) → сколько раз удобрили и сколько надо до плода. */
    private final Map<String, StemProgress> stemProgress = new HashMap<>();

    private static final class StemProgress {
        int count;
        final int need;

        StemProgress(int need) {
            this.need = need;
        }
    }

    private record GriefCfg(boolean enabled, String mode, int delaySeconds, int blocksPerSecond) {}

    private GriefCfg creeperGrief;
    private GriefCfg ghastGrief;
    private boolean endermanEnabled;
    private final Set<String> endermanSpawnWorlds = new HashSet<>();
    private boolean endermanGriefAllowed;
    private GriefRepair griefRepair;

    private boolean doubleDoorsEnabled;
    private boolean autoSaveEnabled;
    private long autoSaveInterval; // тики
    private BukkitTask autoSaveTask;

    private BukkitTask hopperTask;
    private BukkitTask brewTask;
    private BukkitTask babyTask;
    private BukkitTask botTask;
    private BukkitTask minecartTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        int merged = ConfigMerge.merge(getDataFolder(), getResource("config.yml"));
        if (merged > 0) getLogger().info("config.yml: долито новых ключей — " + merged + " (копия в config.yml.bak)");
        loadSettings();
        placedFile = new File(getDataFolder(), "placed-blocks.yml");
        loadPlacedBlocks();
        applyCraftingTweaks();
        deathMessages.load();
        griefRepair = new GriefRepair(this);
        getServer().getPluginManager().registerEvents(this, this);
        applyGrowth();
        startTasks();
        getLogger().info("xma включён. Миры: " + (worldFilter.isEmpty() ? "ВСЕ" : worldFilter)
                + ", печки x" + furnacesMult + ", варка x" + brewingMult
                + ", хопперы cd=" + hopperCooldown + ", рыбалка x" + fishingMult
                + ", овцы " + sheepRegrowTicks + "т, дети +" + babyAgeStep
                + ", randomTick=" + (cropsEnabled ? randomTickSpeed : "—")
                + ", бартер=" + (barterEnabled ? "мгновенный" : "выкл"));
    }

    @Override
    public void onDisable() {
        stopTasks();
        savePlacedBlocks();
        if (griefRepair != null) griefRepair.stop();
    }

    // ── загрузка конфига ────────────────────────────────────────────────
    private void loadSettings() {
        reloadConfig();
        FileConfiguration c = getConfig();

        worldFilter.clear();
        for (String w : c.getStringList("worlds")) {
            if (w != null && !w.isBlank()) worldFilter.add(w.toLowerCase(Locale.ROOT));
        }

        furnacesEnabled = c.getBoolean("furnaces.enabled", true);
        furnacesMult = Math.max(1.0, c.getDouble("furnaces.multiplier", 2.0));

        brewingEnabled = c.getBoolean("brewing.enabled", true);
        brewingMult = Math.max(1.0, c.getDouble("brewing.multiplier", 2.0));
        brewScanInterval = Math.max(1, c.getInt("brewing.scan-interval-ticks", 10));

        hoppersEnabled = c.getBoolean("hoppers.enabled", true);
        hopperCooldown = Math.max(0, c.getInt("hoppers.transfer-cooldown", 2));
        hopperScanInterval = Math.max(1, c.getInt("hoppers.scan-interval-ticks", 5));
        hopperScanRadius = Math.max(0, c.getInt("hoppers.scan-chunk-radius", 3));

        fishingEnabled = c.getBoolean("fishing.enabled", true);
        fishingMult = Math.max(1.0, c.getDouble("fishing.multiplier", 2.0));

        sheepEnabled = c.getBoolean("sheep.enabled", true);
        sheepRegrowTicks = Math.max(1, c.getInt("sheep.regrow-ticks", 100));

        babiesEnabled = c.getBoolean("babies.enabled", true);
        babyInterval = Math.max(1, c.getInt("babies.interval-ticks", 20));
        babyAgeStep = Math.max(1, c.getInt("babies.age-step", 1000));

        cropsEnabled = c.getBoolean("crops.enabled", true);
        randomTickSpeed = Math.max(1, c.getInt("crops.random-tick-speed", 6));

        barterEnabled = c.getBoolean("barter.enabled", true);
        barterPlayerRadius = Math.max(0.0, c.getDouble("barter.player-radius", 24.0));
        loadOutcomes(c);

        botsEnabled = c.getBoolean("bots.enabled", true);
        botTag = c.getString("bots.tag", "bot");
        botRadius = Math.max(1.0, c.getDouble("bots.radius", 32.0));
        botDelayTicks = Math.max(0, c.getInt("bots.delay-ticks", 0));
        botKillOnSpawn = c.getBoolean("bots.kill-on-spawn", true);
        botKillOnEnter = c.getBoolean("bots.kill-on-enter", true);
        llamaNoLeather = c.getBoolean("bots.llama-no-leather", true);

        ironGolemNoPoppy = c.getBoolean("iron-golem.no-poppy", true);
        ironGolemPoppyChance = Math.max(0.0, Math.min(1.0, c.getDouble("iron-golem.poppy-drop-chance", 0.0)));

        minecartsEnabled = c.getBoolean("minecarts.enabled", true);
        minecartBase = Math.max(0.0, c.getDouble("minecarts.base-multiplier", 1.0));
        minecartAdd = Math.max(0.0, c.getDouble("minecarts.add-multiplier", 0.0));
        double rawMax = c.getDouble("minecarts.max-speed", 10.0);
        minecartMaxSpeed = (rawMax == -1.0) ? -1.0 : Math.max(0.1, rawMax);

        antihackEnabled = c.getBoolean("antihack.enabled", true);
        antihackMessage = c.getString("antihack.message", "&cЭта команда недоступна.");
        blockedCommands.clear();
        for (String s : c.getStringList("antihack.commands")) {
            if (s == null || s.isBlank()) continue;
            String name = s.trim().toLowerCase(Locale.ROOT);
            if (name.startsWith("/")) name = name.substring(1);
            int colon = name.indexOf(':');
            if (colon >= 0) name = name.substring(colon + 1);
            blockedCommands.add(name);
        }

        deathMessagesEnabled = c.getBoolean("death-messages.enabled", true);
        doubleDoorsEnabled = c.getBoolean("double-doors.enabled", true);
        autoSaveEnabled = c.getBoolean("auto-save.enabled", true);
        long mins = Math.max(1L, c.getLong("auto-save.interval-minutes", 10L));
        autoSaveInterval = mins * 60L * 20L;
        bedrockTntEnabled = c.getBoolean("bedrock-tnt.enabled", true);

        boneMealEnabled = c.getBoolean("bone-meal.enabled", true);
        boneMealCaneEnabled = boneMealEnabled && c.getBoolean("bone-meal.sugar-cane.enabled", true);
        caneMin = Math.max(1, c.getInt("bone-meal.sugar-cane.min-blocks", 2));
        caneMax = Math.max(caneMin, c.getInt("bone-meal.sugar-cane.max-blocks", 4));
        boneMealCactusEnabled = boneMealEnabled && c.getBoolean("bone-meal.cactus.enabled", true);
        cactusMin = Math.max(1, c.getInt("bone-meal.cactus.min-blocks", 1));
        cactusMax = Math.max(cactusMin, c.getInt("bone-meal.cactus.max-blocks", 2));
        boneMealStemsEnabled = boneMealEnabled && c.getBoolean("bone-meal.stems.enabled", true);
        stemMinUses = Math.max(1, c.getInt("bone-meal.stems.min-uses", 2));
        stemMaxUses = Math.max(stemMinUses, c.getInt("bone-meal.stems.max-uses", 3));

        fortuneAxeEnabled = c.getBoolean("fortune-axe.enabled", true);
        fortuneChancePerLevel = Math.max(0.0, Math.min(1.0, c.getDouble("fortune-axe.chance-per-level", 0.25)));
        fortuneMinMult = Math.max(1, c.getInt("fortune-axe.min-multiplier", 2));
        fortuneMaxMult = Math.max(fortuneMinMult, c.getInt("fortune-axe.max-multiplier", 3));
        unstripEnabled = c.getBoolean("unstrip.enabled", true);
        craftingEnabled = c.getBoolean("crafting.enabled", true);
        sandstoneOutput = Math.max(1, c.getInt("crafting.sandstone-output", 4));
        trapdoorOutput = Math.max(1, c.getInt("crafting.wooden-trapdoor-output", 4));

        creeperGrief = readGriefCfg(c, "anti-creeper-grief");
        ghastGrief = readGriefCfg(c, "anti-ghast-grief");

        endermanEnabled = c.getBoolean("anti-enderman.enabled", true);
        endermanSpawnWorlds.clear();
        for (String s : c.getStringList("anti-enderman.spawn-worlds")) {
            if (s != null && !s.isBlank()) endermanSpawnWorlds.add(s.trim().toLowerCase(Locale.ROOT));
        }
        endermanGriefAllowed = c.getBoolean("anti-enderman.grief", false);
    }

    private GriefCfg readGriefCfg(FileConfiguration c, String path) {
        String mode = c.getString(path + ".mode", "rebuild");
        if (!"rebuild".equalsIgnoreCase(mode) && !"nothing".equalsIgnoreCase(mode)) {
            getLogger().warning(path + ".mode: неизвестное значение '" + mode + "' — используется rebuild");
            mode = "rebuild";
        }
        return new GriefCfg(
                c.getBoolean(path + ".enabled", true),
                mode.toLowerCase(Locale.ROOT),
                Math.max(0, c.getInt(path + ".delay-seconds", 3)),
                Math.max(1, c.getInt(path + ".blocks-per-second", 20)));
    }

    /** Простой взвешенный лут-предмет. */
    private void loadOutcomes(FileConfiguration c) {
        outcomes.clear();
        List<?> list = c.getList("barter.outcomes");
        if (list == null) return;
        for (Object o : list) {
            if (!(o instanceof java.util.Map<?, ?> map)) continue;
            String itemName = str(map.get("item"));
            if (itemName == null) continue;
            Material mat = Material.matchMaterial(itemName);
            if (mat == null || !mat.isItem()) {
                getLogger().warning("barter.outcomes: неизвестный предмет '" + itemName + "' — пропуск");
                continue;
            }
            int weight = Math.max(1, intOf(map.get("weight"), 1));
            int min = Math.max(1, intOf(map.get("min"), 1));
            int max = Math.max(min, intOf(map.get("max"), min));
            outcomes.add(new Outcome(mat, weight, min, max));
        }
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }

    private static int intOf(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try { return o == null ? def : Integer.parseInt(String.valueOf(o).trim()); }
        catch (NumberFormatException e) { return def; }
    }

    // ── миры ────────────────────────────────────────────────────────────
    private boolean worldOk(World w) {
        return worldFilter.isEmpty() || worldFilter.contains(w.getName().toLowerCase(Locale.ROOT));
    }

    private List<World> enabledWorlds() {
        List<World> out = new ArrayList<>();
        if (worldFilter.isEmpty()) {
            out.addAll(Bukkit.getWorlds());
        } else {
            for (String name : worldFilter) {
                World w = Bukkit.getWorld(name);
                if (w != null) out.add(w);
            }
        }
        return out;
    }

    /** randomTickSpeed в мирах из фильтра (или во всех). */
    private void applyGrowth() {
        if (!cropsEnabled) return;
        for (World w : enabledWorlds()) {
            try {
                if (w.getGameRuleValue(GameRule.RANDOM_TICK_SPEED) != randomTickSpeed) {
                    w.setGameRule(GameRule.RANDOM_TICK_SPEED, randomTickSpeed);
                }
            } catch (Throwable t) {
                getLogger().warning("Не удалось выставить randomTickSpeed в " + w.getName() + ": " + t);
            }
        }
    }

    // ── задачи ──────────────────────────────────────────────────────────
    private void startTasks() {
        stopTasks();
        if (hoppersEnabled) {
            hopperTask = new BukkitRunnable() {
                @Override public void run() { scanTiles(true); }
            }.runTaskTimer(this, 20L, hopperScanInterval);
        }
        if (brewingEnabled) {
            brewTask = new BukkitRunnable() {
                @Override public void run() { scanTiles(false); }
            }.runTaskTimer(this, 20L, brewScanInterval);
        }
        if (babiesEnabled) {
            babyTask = new BukkitRunnable() {
                @Override public void run() { growBabies(); }
            }.runTaskTimer(this, 20L, babyInterval);
        }
        if (botsEnabled) {
            botTask = new BukkitRunnable() {
                @Override public void run() { removeTradersNearBots(); }
            }.runTaskTimer(this, 20L, 20L);
        }
        if (minecartsEnabled && (minecartBase != 1.0 || minecartAdd > 0.0)) {
            minecartTask = new BukkitRunnable() {
                @Override public void run() { tickMinecarts(); }
            }.runTaskTimer(this, 1L, 1L);
        }
        if (autoSaveEnabled) {
            autoSaveTask = new BukkitRunnable() {
                @Override public void run() {
                    for (World w : Bukkit.getWorlds()) w.save();
                    Bukkit.savePlayers();
                }
            }.runTaskTimer(this, autoSaveInterval, autoSaveInterval);
        }
    }

    private void stopTasks() {
        if (hopperTask != null) { hopperTask.cancel(); hopperTask = null; }
        if (brewTask != null) { brewTask.cancel(); brewTask = null; }
        if (babyTask != null) { babyTask.cancel(); babyTask = null; }
        if (botTask != null) { botTask.cancel(); botTask = null; }
        if (minecartTask != null) { minecartTask.cancel(); minecartTask = null; }
        if (autoSaveTask != null) { autoSaveTask.cancel(); autoSaveTask = null; }
        minecartState.clear();
    }

    /**
     * Сканирует чанки вокруг игроков в включённых мирах.
     * @param doHoppers true — трогать хопперы, false — зельеварки.
     */
    private void scanTiles(boolean doHoppers) {
        int targetBrew = Math.max(1, (int) Math.round(400.0 / brewingMult));
        Set<Chunk> seen = new HashSet<>();
        for (World world : Bukkit.getWorlds()) {
            if (!worldOk(world)) continue;
            for (Player p : world.getPlayers()) {
                int cx = p.getLocation().getBlockX() >> 4;
                int cz = p.getLocation().getBlockZ() >> 4;
                int r = hopperScanRadius;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        int x = cx + dx, z = cz + dz;
                        if (!world.isChunkLoaded(x, z)) continue;
                        Chunk ch = world.getChunkAt(x, z);
                        if (!seen.add(ch)) continue;
                        for (BlockState bs : ch.getTileEntities()) {
                            if (doHoppers) {
                                if (bs instanceof Hopper h && h.getTransferCooldown() != hopperCooldown) {
                                    h.setTransferCooldown(hopperCooldown);
                                    bs.update(true, false);
                                }
                            } else {
                                if (bs instanceof BrewingStand st) {
                                    int t = st.getBrewingTime();
                                    if (t > targetBrew) {
                                        st.setBrewingTime(targetBrew);
                                        bs.update(true, false);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void growBabies() {
        for (World world : Bukkit.getWorlds()) {
            if (!worldOk(world)) continue;
            for (Player p : world.getPlayers()) {
                for (Entity e : p.getNearbyEntities(16, 16, 16)) {
                    if (e instanceof Ageable a && !a.isAdult() && a.getAge() < 0) {
                        a.setAge(Math.min(0, a.getAge() + babyAgeStep));
                    }
                }
            }
        }
    }

    /** Убивает вошедших в радиус торговцев (после delay-ticks). kill-on-enter. */
    private void removeTradersNearBots() {
        if (botTag == null || botTag.isBlank()) return;
        long now = System.currentTimeMillis();
        long delayMs = botDelayTicks * 50L;
        Set<UUID> seen = new HashSet<>();
        for (World world : Bukkit.getWorlds()) {
            if (!worldOk(world)) continue;
            for (Player p : world.getPlayers()) {
                if (!p.getScoreboardTags().contains(botTag)) continue;
                for (Entity e : p.getNearbyEntities(botRadius, botRadius, botRadius)) {
                    if (e.getType() != EntityType.WANDERING_TRADER) continue;
                    UUID id = e.getUniqueId();
                    seen.add(id);
                    if (!botKillOnEnter) continue;
                    long since = botTraderSeen.computeIfAbsent(id, k -> now);
                    if (now - since >= delayMs) {
                        e.remove();
                        botTraderSeen.remove(id);
                        seen.remove(id);
                    }
                }
            }
        }
        // чистим «зависшие» записи (торговец ушёл/умер/вышел из радиуса)
        botTraderSeen.keySet().removeIf(id -> {
            if (!seen.contains(id)) return true;
            Entity ent = Bukkit.getEntity(id);
            return ent == null || !ent.isValid();
        });
    }

    /** Вагонетки: base — потолок обычной скорости (0=стоп,1=ваниль), add — разгон за блок. */
    private void tickMinecarts() {
        double baseCap = 0.4 * minecartBase;                 // потолок «обычной» скорости
        double hardCap = minecartMaxSpeed < 0 ? Double.MAX_VALUE : minecartMaxSpeed;
        boolean useAdd = minecartAdd > 0.0;
        double engineCap = useAdd ? hardCap : baseCap;       // при разгоне потолок = max-speed
        Set<UUID> seen = new HashSet<>();
        for (World world : Bukkit.getWorlds()) {
            if (!worldOk(world)) continue;
            for (Minecart mc : world.getEntitiesByClass(Minecart.class)) {
                UUID id = mc.getUniqueId();
                seen.add(id);
                Vector v = mc.getVelocity();
                double vx = v.getX(), vz = v.getZ();
                double sp = Math.sqrt(vx * vx + vz * vz);

                if (minecartBase <= 0.0) {                   // base 0 = вагонетки стоят
                    if (mc.getMaxSpeed() != 0.0) mc.setMaxSpeed(0.0);
                    if (sp > 1.0e-4) mc.setVelocity(new Vector(0, v.getY(), 0));
                    minecartState.remove(id);
                    continue;
                }
                if (mc.getMaxSpeed() != engineCap) mc.setMaxSpeed(engineCap);
                if (!useAdd) { minecartState.remove(id); continue; }

                Location loc = mc.getLocation();
                double x = loc.getX(), z = loc.getZ();
                double[] st = minecartState.computeIfAbsent(id, k -> new double[]{x, z, 0.0});
                double dx = x - st[0], dz = z - st[1];
                double dist = Math.sqrt(dx * dx + dz * dz);
                st[0] = x; st[1] = z;
                if (sp < 1.0e-4) { st[2] = 0.0; continue; } // стоячую не толкаем
                st[2] += dist;

                double oldSp = sp;
                boolean changed = false;
                while (st[2] >= 1.0 && sp < hardCap) {
                    st[2] -= 1.0;
                    sp = Math.min(hardCap, sp + minecartAdd);
                    changed = true;
                }
                if (st[2] > 1.0) st[2] = 1.0;               // не копим «залп» после лага
                if (changed) {
                    double dirx = vx / oldSp, dirz = vz / oldSp;
                    mc.setVelocity(new Vector(dirx * sp, v.getY(), dirz * sp));
                }
            }
        }
        minecartState.keySet().removeIf(id -> !seen.contains(id));
    }

    /** Есть ли игрок с тегом bot в радиусе от точки. */
    private boolean nearBot(Location loc) {
        if (botTag == null || botTag.isBlank()) return false;
        World w = loc.getWorld();
        if (w == null) return false;
        for (Entity e : w.getNearbyEntities(loc, botRadius, botRadius, botRadius)) {
            if (e instanceof Player p && p.getScoreboardTags().contains(botTag)) return true;
        }
        return false;
    }

    // ── события ─────────────────────────────────────────────────────────
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        if (!antihackEnabled || blockedCommands.isEmpty()) return;
        String m = e.getMessage();
        if (m.isEmpty() || m.charAt(0) != '/') return;
        String s = m.substring(1).trim();
        if (s.isEmpty()) return;
        int sp = s.indexOf(' ');
        String name = (sp < 0 ? s : s.substring(0, sp)).toLowerCase(Locale.ROOT);
        int colon = name.indexOf(':');
        if (colon >= 0) name = name.substring(colon + 1);
        if (!blockedCommands.contains(name)) return;
        Player p = e.getPlayer();
        if (p.hasPermission("xma.bypass")) return; // разрешённая группа
        e.setCancelled(true);
        if (antihackMessage != null && !antihackMessage.isEmpty()) {
            p.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(antihackMessage));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnace(FurnaceStartSmeltEvent e) {
        if (!furnacesEnabled || furnacesMult <= 1.0) return;
        Block b = e.getBlock();
        if (b == null || !worldOk(b.getWorld())) return;
        int base = e.getTotalCookTime();
        if (base > 0) e.setTotalCookTime(Math.max(1, (int) Math.round(base / furnacesMult)));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!fishingEnabled || fishingMult <= 1.0) return;
        if (!(e.getEntity() instanceof FishHook hook)) return;
        if (!worldOk(hook.getWorld())) return;
        int min = hook.getMinWaitTime();
        int max = hook.getMaxWaitTime();
        hook.setWaitTime(Math.max(1, (int) Math.round(min / fishingMult)),
                Math.max(1, (int) Math.round(max / fishingMult)));
        // applyLure остаётся true → «Приманка» стакается поверх
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent e) {
        if (!sheepEnabled) return;
        if (!(e.getEntity() instanceof Sheep sheep)) return;
        if (!worldOk(sheep.getWorld())) return;
        final Sheep s = sheep;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (s.isValid() && s.isSheared()) s.setSheared(false);
        }, sheepRegrowTicks);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!barterEnabled) return;
        LivingEntity le = e.getEntity();
        if (!(le instanceof Piglin piglin)) return; // PiglinBrute не бартерит
        if (!worldOk(piglin.getWorld())) return;
        Item item = e.getItem();
        if (item.getItemStack().getType() != Material.GOLD_INGOT) return;

        e.setCancelled(true);
        item.remove();

        ItemStack out = rollOutcome();
        Location loc = piglin.getLocation();
        Player nearest = nearestPlayer(loc, barterPlayerRadius);
        if (nearest != null) {
            java.util.Map<Integer, ItemStack> left = nearest.getInventory().addItem(out);
            for (ItemStack rem : left.values()) {
                if (rem != null && rem.getType() != Material.AIR) loc.getWorld().dropItem(loc, rem);
            }
        } else {
            loc.getWorld().dropItem(loc, out);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        if (!ironGolemNoPoppy && !llamaNoLeather) return;
        EntityType type = e.getEntityType();
        if (ironGolemNoPoppy && type == EntityType.IRON_GOLEM) {
            // poppy-drop-chance = шанс, что мак уцелеет; иначе убираем
            if (rng.nextDouble() >= ironGolemPoppyChance) {
                e.getDrops().removeIf(it -> it != null && it.getType() == Material.POPPY);
            }
        } else if (llamaNoLeather && type == EntityType.TRADER_LLAMA) {
            e.getDrops().removeIf(it -> it != null && it.getType() == Material.LEATHER);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) {
        if (!botsEnabled || !botKillOnSpawn) return;
        if (e.getEntityType() != EntityType.WANDERING_TRADER) return;
        World w = e.getLocation().getWorld();
        if (w == null || !worldOk(w)) return;
        if (nearBot(e.getLocation())) e.setCancelled(true);
    }

    /** Лёгкое ломание бедрока: взрыв динамита ломает бедрок ровно под ним (+1 Y). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTntExplode(EntityExplodeEvent e) {
        if (!bedrockTntEnabled) return;
        if (!(e.getEntity() instanceof TNTPrimed)) return;
        Location loc = e.getLocation();
        World w = loc.getWorld();
        if (w == null || !worldOk(w)) return;
        // позиция взрыва — низ TNT; бедрок должен быть строго на 1 блок ниже (y-1)
        Block under = w.getBlockAt(loc.getBlockX(), (int) Math.floor(loc.getY()) - 1, loc.getBlockZ());
        if (under.getType() == Material.BEDROCK && !e.blockList().contains(under)) {
            e.blockList().add(under); // ваниль бедрок не ломает — добавляем в список разрушения
        }
    }

    /**
     * Антигриф криперов/гастов: rebuild — сломанное восстанавливается
     * (см. GriefRepair), nothing — взрыв вообще ничего не ломает.
     * В обоих режимах блоки НЕ ломаются ванилью: нет ни дропа (дюп
     * «взрыв + восстановление»), ни двойного лута. Разрушение делаем
     * сами, без физики — вода/песок не затапливают яму сразу.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGriefExplode(EntityExplodeEvent e) {
        GriefCfg cfg;
        Entity src = e.getEntity();
        if (src instanceof Creeper) cfg = creeperGrief;
        else if (src instanceof LargeFireball) cfg = ghastGrief;
        else return;
        if (cfg == null || !cfg.enabled()) return;
        World w = e.getLocation().getWorld();
        if (w == null || !worldOk(w)) return;
        if (e.blockList().isEmpty()) return;
        if ("nothing".equals(cfg.mode())) {
            e.blockList().clear(); // взрыв не ломает ничего
        } else {
            // блоки ещё стоят — снимаем состояние и чиним через delaySeconds
            griefRepair.schedule(e.blockList(), cfg.delaySeconds(), cfg.blocksPerSecond());
            for (Block b : e.blockList()) {
                b.setBlockData(Material.AIR.createBlockData(), false); // ломаем сами, без дропа и физики
            }
            e.blockList().clear(); // ваниль ничего не ломает → нет предметов-дюпов
        }
    }

    /** Эндермены спавнятся только в мирах из anti-enderman.spawn-worlds (пусто = все). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEndermanSpawn(EntitySpawnEvent e) {
        if (!endermanEnabled || endermanSpawnWorlds.isEmpty()) return;
        if (e.getEntityType() != EntityType.ENDERMAN) return;
        World w = e.getLocation().getWorld();
        if (w == null) return;
        if (!endermanSpawnWorlds.contains(w.getName().toLowerCase(Locale.ROOT))) {
            e.setCancelled(true);
        }
    }

    /** anti-enderman.grief: false — эндермены не берут и не ставят блоки. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEndermanChangeBlock(EntityChangeBlockEvent e) {
        if (!endermanEnabled || endermanGriefAllowed) return;
        if (e.getEntityType() != EntityType.ENDERMAN) return;
        e.setCancelled(true);
    }

    // ── крафт-твики: выход песчаника и деревянных люков ─────────────────

    private void applyCraftingTweaks() {
        if (!craftingEnabled) return;
        tweakRecipe(NamespacedKey.minecraft("sandstone"), sandstoneOutput);
        for (Material m : Material.values()) {
            String name = m.name();
            if (!name.endsWith("_TRAPDOOR") || m == Material.IRON_TRAPDOOR) continue;
            tweakRecipe(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)), trapdoorOutput);
        }
    }

    /** Перерегистрировать shaped-рецепт с другим выходом (форма и ингредиенты — те же). */
    private void tweakRecipe(NamespacedKey key, int output) {
        if (output <= 1) return;
        Recipe old = Bukkit.getRecipe(key);
        if (!(old instanceof ShapedRecipe shaped)) return;
        ItemStack result = shaped.getResult();
        if (result == null || result.getAmount() == output) return;
        ShapedRecipe renewed = new ShapedRecipe(key, new ItemStack(result.getType(), output));
        renewed.shape(shaped.getShape());
        for (Map.Entry<Character, ItemStack> e : shaped.getIngredientMap().entrySet()) {
            if (e.getValue() != null) renewed.setIngredient(e.getKey(), e.getValue());
        }
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(renewed);
    }

    // ── защита от мискликов: ПКМ по обтёсанному блоку — обратно в обычный ──

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUnstrip(PlayerInteractEvent e) {
        if (!unstripEnabled || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot slot = e.getHand();
        if (slot != null && slot != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (p.isSneaking()) return;
        Block b = e.getClickedBlock();
        if (b == null || !worldOk(b.getWorld())) return;
        ItemStack held = p.getInventory().getItemInMainHand();
        boolean emptyHand = held == null || held.getType() == Material.AIR;
        if (!emptyHand && !isAxe(held.getType())) return; // с другим предметом в руке — не мешаем
        Material stripped = b.getType();
        String name = stripped.name();
        if (!name.startsWith("STRIPPED_")) return;
        Material original;
        try {
            original = Material.valueOf(name.substring("STRIPPED_".length()));
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (!original.isBlock()) return;
        BlockData newData = original.createBlockData();
        if (b.getBlockData() instanceof Orientable old && newData instanceof Orientable orientable) {
            orientable.setAxis(old.getAxis());
        }
        b.setBlockData(newData, false);
        e.setCancelled(true);
    }

    // ── удача на топоре: только блоки из #minecraft:logs, шанс ×25% за уровень → дроп ×(min..max) ──

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAxeFortune(BlockBreakEvent e) {
        if (!fortuneAxeEnabled) return;
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (tool == null || !isAxe(tool.getType())) return;
        if (tool.containsEnchantment(Enchantment.SILK_TOUCH)) return;
        int level = tool.getEnchantmentLevel(Enchantment.FORTUNE);
        if (level <= 0) return;
        Block b = e.getBlock();
        if (!worldOk(b.getWorld())) return;
        if (!Tag.LOGS.isTagged(b.getType())) return; // множитель — только для #minecraft:logs (брёвна/стебли/гифы и т.п.), кровать и пр. не дюпаются
        if (placedBlocks.contains(blockKey(b))) return; // блок поставил игрок — без множителя (антидюп)
        double chance = Math.min(1.0, level * fortuneChancePerLevel);
        if (rng.nextDouble() >= chance) return;
        int multiplier = fortuneMinMult + rng.nextInt(fortuneMaxMult - fortuneMinMult + 1);
        if (multiplier <= 1) return;
        List<ItemStack> drops = new ArrayList<>(b.getDrops(tool));
        if (drops.isEmpty()) return;
        Location at = b.getLocation().add(0.5, 0.5, 0.5);
        World w = b.getWorld();
        Bukkit.getScheduler().runTask(this, () -> {
            for (ItemStack drop : drops) {
                for (int i = 1; i < multiplier; i++) {
                    w.dropItemNaturally(at, drop.clone());
                }
            }
        });
    }

    private static boolean isAxe(Material type) {
        String name = type.name();
        return name.endsWith("_AXE") && !name.endsWith("PICKAXE");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaceTrack(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        if (b != null && worldOk(b.getWorld())) placedBlocks.add(blockKey(b));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreakCleanup(BlockBreakEvent e) {
        placedBlocks.remove(blockKey(e.getBlock()));
    }

    private static String blockKey(Block b) {
        return b.getWorld().getUID() + "|" + b.getX() + "|" + b.getY() + "|" + b.getZ();
    }

    private void loadPlacedBlocks() {
        placedBlocks.clear();
        if (placedFile == null || !placedFile.exists()) return;
        try {
            placedBlocks.addAll(YamlConfiguration.loadConfiguration(placedFile).getStringList("blocks"));
        } catch (Exception ex) {
            getLogger().warning("placed-blocks.yml: " + ex.getMessage());
        }
    }

    private void savePlacedBlocks() {
        if (placedFile == null) return;
        try {
            getDataFolder().mkdirs();
            YamlConfiguration y = new YamlConfiguration();
            y.set("blocks", new ArrayList<>(placedBlocks));
            y.save(placedFile);
        } catch (Exception ex) {
            getLogger().warning("placed-blocks.yml: " + ex.getMessage());
        }
    }

    // ── костная мука+: тростник, кактусы и стебли арбуза/тыквы ──────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBoneMeal(PlayerInteractEvent e) {
        if (!boneMealEnabled || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot slot = e.getHand();
        if (slot != null && slot != EquipmentSlot.HAND) return; // только основная рука — без дублей
        Block b = e.getClickedBlock();
        if (b == null || !worldOk(b.getWorld())) return;
        Player p = e.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        if (held == null || held.getType() != Material.BONE_MEAL) return;

        Material type = b.getType();
        if (type == Material.SUGAR_CANE && boneMealCaneEnabled) {
            if (growColumn(b, Material.SUGAR_CANE, caneMin, caneMax)) {
                consumeBoneMeal(p);
                e.setCancelled(true);
            }
        } else if (type == Material.CACTUS && boneMealCactusEnabled) {
            if (growColumn(b, Material.CACTUS, cactusMin, cactusMax)) {
                consumeBoneMeal(p);
                e.setCancelled(true);
            }
        } else if (boneMealStemsEnabled
                && (isStemType(type) || type == Material.MELON || type == Material.PUMPKIN)) {
            if (fertilizeStem(p, b)) e.setCancelled(true); // тратит костную муку сам, когда нужно
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStemBreak(BlockBreakEvent e) {
        if (!boneMealEnabled || !boneMealStemsEnabled) return;
        Block stem = resolveStem(e.getBlock());
        if (stem != null) stemProgress.remove(stemKey(stem));
    }

    /** Достроить столбик вверх от вершины: случайное число блоков min..max (сколько влезет). */
    private boolean growColumn(Block clicked, Material type, int min, int max) {
        Block top = clicked;
        while (top.getRelative(BlockFace.UP).getType() == type) top = top.getRelative(BlockFace.UP);
        World w = clicked.getWorld();
        int desired = min + rng.nextInt(max - min + 1);
        int placed = 0;
        Block cur = top;
        while (placed < desired) {
            Block above = cur.getRelative(BlockFace.UP);
            if (above.getY() >= w.getMaxHeight() || above.getType() != Material.AIR) break;
            above.setType(type, false);
            placed++;
            cur = above;
        }
        if (placed > 0) sparkle(cur);
        return placed > 0;
    }

    /**
     * Стебель арбуза/тыквы: каждое удобрение +1 к счётчику; когда накопится
     * min..max использований (случайно на стебель) — рядом вырастает плод.
     */
    private boolean fertilizeStem(Player p, Block clicked) {
        Block stem = resolveStem(clicked);
        if (stem == null) return false;
        Material fruit = fruitForStem(stem.getType());
        if (fruit == null) return false;
        String key = stemKey(stem);
        StemProgress prog = stemProgress.get(key);
        if (prog == null) {
            int need = stemMinUses + rng.nextInt(stemMaxUses - stemMinUses + 1);
            prog = new StemProgress(need);
            stemProgress.put(key, prog);
        }
        Block spot = findFruitSpot(stem);
        if (prog.count >= prog.need) {
            if (spot == null) return false; // порог уже набран, но места нет — муку не тратим
            placeFruit(stem, spot, fruit);
            stemProgress.remove(key);
            consumeBoneMeal(p);
            return true;
        }
        prog.count++;
        consumeBoneMeal(p);
        advanceStemAge(stem);
        sparkle(stem);
        if (prog.count >= prog.need && spot != null) {
            placeFruit(stem, spot, fruit);
            stemProgress.remove(key);
        }
        return true;
    }

    private void placeFruit(Block stem, Block spot, Material fruit) {
        spot.setType(fruit, false);
        attachStem(stem, faceBetween(stem, spot), fruit);
        sparkle(spot);
    }

    private void attachStem(Block stem, BlockFace face, Material fruit) {
        Material attached = fruit == Material.MELON ? Material.ATTACHED_MELON_STEM : Material.ATTACHED_PUMPKIN_STEM;
        BlockData data = attached.createBlockData();
        if (data instanceof Directional d) {
            d.setFacing(face);
            stem.setBlockData(d, false);
        }
    }

    private void advanceStemAge(Block stem) {
        var data = stem.getBlockData();
        if (data instanceof org.bukkit.block.data.Ageable age && age.getAge() < age.getMaximumAge()) {
            age.setAge(Math.min(age.getMaximumAge(), age.getAge() + 3));
            stem.setBlockData(age, false);
        }
    }

    private Block findFruitSpot(Block stem) {
        BlockFace[] faces = horizFaces();
        int start = rng.nextInt(faces.length);
        for (int i = 0; i < faces.length; i++) {
            Block target = stem.getRelative(faces[(start + i) % faces.length]);
            if (target.getType() != Material.AIR) continue;
            if (!isStemSupport(target.getRelative(BlockFace.DOWN))) continue;
            return target;
        }
        return null;
    }

    private static boolean isStemSupport(Block below) {
        return switch (below.getType()) {
            case FARMLAND, DIRT, GRASS_BLOCK, COARSE_DIRT, ROOTED_DIRT, MUD, PODZOL, MYCELIUM, MOSS_BLOCK -> true;
            default -> false;
        };
    }

    private static boolean isStemType(Material t) {
        return switch (t) {
            case MELON_STEM, PUMPKIN_STEM, ATTACHED_MELON_STEM, ATTACHED_PUMPKIN_STEM -> true;
            default -> false;
        };
    }

    private static Material fruitForStem(Material stemType) {
        return switch (stemType) {
            case MELON_STEM, ATTACHED_MELON_STEM -> Material.MELON;
            case PUMPKIN_STEM, ATTACHED_PUMPKIN_STEM -> Material.PUMPKIN;
            default -> null;
        };
    }

    /** Клик по плоду тоже работает: ищем прикреплённый стебель рядом. */
    private Block resolveStem(Block clicked) {
        Material t = clicked.getType();
        if (isStemType(t)) return clicked;
        Material attached = t == Material.MELON ? Material.ATTACHED_MELON_STEM
                : t == Material.PUMPKIN ? Material.ATTACHED_PUMPKIN_STEM : null;
        if (attached == null) return null;
        for (BlockFace f : horizFaces()) {
            Block n = clicked.getRelative(f);
            if (n.getType() == attached) return n;
        }
        return null;
    }

    private static BlockFace[] horizFaces() {
        return new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
    }

    private static BlockFace faceBetween(Block from, Block to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? BlockFace.EAST : BlockFace.WEST;
        return dz > 0 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    private static String stemKey(Block b) {
        return b.getWorld().getUID() + "|" + b.getX() + "|" + b.getY() + "|" + b.getZ();
    }

    private void sparkle(Block b) {
        b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.5, 0.5),
                8, 0.3, 0.3, 0.3, 0.0);
    }

    private static void consumeBoneMeal(Player p) {
        ItemStack held = p.getInventory().getItemInMainHand();
        if (held == null || held.getType() != Material.BONE_MEAL) return;
        if (held.getAmount() <= 1) p.getInventory().setItemInMainHand(null);
        else held.setAmount(held.getAmount() - 1);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (!deathMessagesEnabled) return;
        String msg = deathMessages.pick(e.getEntity(), e.getDamageSource());
        if (msg != null) e.setDeathMessage(msg);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDoor(PlayerInteractEvent e) {
        if (!doubleDoorsEnabled) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        if (!(b.getBlockData() instanceof Door door)) return;
        if (!worldOk(b.getWorld())) return;
        boolean newOpen = !door.isOpen();
        for (BlockFace side : sideFaces(door.getFacing())) {
            togglePartner(b, side, door.getFacing(), newOpen);
        }
    }

    /** Две горизонтальные грани, перпендикулярные facing (лево/право от двери). */
    private static BlockFace[] sideFaces(BlockFace facing) {
        return switch (facing) {
            case NORTH, SOUTH -> new BlockFace[]{BlockFace.EAST, BlockFace.WEST};
            case EAST, WEST -> new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH};
            default -> new BlockFace[0];
        };
    }

    private void togglePartner(Block b, BlockFace side, BlockFace facing, boolean open) {
        Block nb = b.getRelative(side);
        if (nb.getBlockData() instanceof Door nd && nd.getFacing() == facing) {
            final Block fb = nb;
            Bukkit.getScheduler().runTask(this, () -> setDoorOpen(fb, open));
        }
    }

    private void setDoorOpen(Block b, boolean open) {
        if (b.getBlockData() instanceof Openable o) {
            o.setOpen(open);
            b.setBlockData(o, false);
        }
    }

    private Player nearestPlayer(Location loc, double radius) {
        Player best = null;
        double bestSq = radius * radius;
        for (Entity e : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (!(e instanceof Player p)) continue;
            double d = p.getLocation().distanceSquared(loc);
            if (d <= bestSq) { bestSq = d; best = p; }
        }
        return best;
    }

    private ItemStack rollOutcome() {
        if (outcomes.isEmpty()) return new ItemStack(Material.IRON_NUGGET, 1);
        int total = 0;
        for (Outcome o : outcomes) total += o.weight;
        int roll = rng.nextInt(total);
        for (Outcome o : outcomes) {
            roll -= o.weight;
            if (roll < 0) {
                int amt = o.min + (o.max > o.min ? rng.nextInt(o.max - o.min + 1) : 0);
                return new ItemStack(o.material, amt);
            }
        }
        Outcome o = outcomes.get(outcomes.size() - 1);
        return new ItemStack(o.material, o.min);
    }

    private static final class Outcome {
        final Material material;
        final int weight, min, max;
        Outcome(Material m, int w, int mn, int mx) { material = m; weight = w; min = mn; max = mx; }
    }

    // ── команды ─────────────────────────────────────────────────────────
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("hat")) {
            return handleHat(sender);
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            loadSettings();
            deathMessages.load();
            applyGrowth();
            startTasks();
            sender.sendMessage("[xma] Конфиг перезагружен.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("[xma] Миры: " + (worldFilter.isEmpty() ? "ВСЕ" : worldFilter)
                    + " | печки x" + furnacesMult + " | варка x" + brewingMult
                    + " | хопперы cd=" + hopperCooldown + " | рыбалка x" + fishingMult
                    + " | овцы " + sheepRegrowTicks + "т | дети +" + babyAgeStep
                    + " | randomTick=" + (cropsEnabled ? randomTickSpeed : "—")
                    + " | бартер=" + (barterEnabled ? "мгновенный" : "выкл")
                    + " | смерть=" + (deathMessagesEnabled ? "вкл" : "выкл")
                    + " | двойн.двери=" + (doubleDoorsEnabled ? "вкл" : "выкл")
                    + " | автосейв=" + (autoSaveEnabled ? (autoSaveInterval / 1200) + "м" : "выкл")
                    + " | костная мука=" + (boneMealEnabled ? "вкл" : "выкл")
                    + " | удача-топор(logs)=" + (fortuneAxeEnabled ? "вкл" : "выкл")
                    + " | снятие коры-обратно=" + (unstripEnabled ? "вкл" : "выкл")
                    + " | крафт=" + (craftingEnabled ? sandstoneOutput + "/" + trapdoorOutput : "выкл")
                    + " | бедрок-TNT=" + (bedrockTntEnabled ? "вкл" : "выкл")
                    + " | крипер-гриф=" + (creeperGrief != null && creeperGrief.enabled() ? creeperGrief.mode() : "выкл")
                    + " | гаст-гриф=" + (ghastGrief != null && ghastGrief.enabled() ? ghastGrief.mode() : "выкл")
                    + " | эндермен: спавн=" + (!endermanEnabled ? "выкл"
                        : (endermanSpawnWorlds.isEmpty() ? "везде" : endermanSpawnWorlds.size() + " мир(а)")
                        + ", grief=" + (endermanGriefAllowed ? "on" : "off")));
            return true;
        }
        sender.sendMessage("[xma] /xma reload | status");
        return true;
    }

    /** /hat — надеть предмет из основной руки на голову (шлем), старый шлем — в руку. */
    private boolean handleHat(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("[xma] Только для игроков.");
            return true;
        }
        if (!p.hasPermission("xma.hat")) {
            p.sendMessage("§cНет прав на /hat.");
            return true;
        }
        ItemStack held = p.getInventory().getItemInMainHand();
        if (held.getType().isAir()) {
            p.sendMessage("§cВозьми предмет в основную руку.");
            return true;
        }
        ItemStack oldHelmet = p.getInventory().getHelmet();
        p.getInventory().setHelmet(held.clone());
        p.getInventory().setItemInMainHand(oldHelmet == null ? new ItemStack(Material.AIR) : oldHelmet);
        p.sendMessage("§aПредмет надет на голову.");
        return true;
    }
}