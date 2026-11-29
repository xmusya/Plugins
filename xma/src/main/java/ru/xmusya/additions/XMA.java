package ru.xmusya.additions;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Hopper;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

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

    private BukkitTask hopperTask;
    private BukkitTask brewTask;
    private BukkitTask babyTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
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
    }

    private void stopTasks() {
        if (hopperTask != null) { hopperTask.cancel(); hopperTask = null; }
        if (brewTask != null) { brewTask.cancel(); brewTask = null; }
        if (babyTask != null) { babyTask.cancel(); babyTask = null; }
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

    // ── события ─────────────────────────────────────────────────────────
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
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            loadSettings();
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
                    + " | бартер=" + (barterEnabled ? "мгновенный" : "выкл"));
            return true;
        }
        sender.sendMessage("[xma] /xma reload | status");
        return true;
    }
}