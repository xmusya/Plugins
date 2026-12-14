package ru.xmusya.additions;

import io.papermc.paper.block.TileStateInventoryHolder;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Отложенное восстановление блоков после взрыва (антигриф криперов/гастов).
 * Снимок состояния делается в момент события (блоки ещё стоят), само
 * восстановление — через delaySeconds; blocksPerSecond — именно СКОРОСТЬ
 * (дробная доля блока каждый тик, а не пачка раз в секунду): блоки
 * возвращаются плавно, по одному. Восстанавливается BlockData (состояния),
 * содержимое контейнеров и текст табличек. Если в яму успела стечь вода
 * или лава — они заменяются восстанавливаемым блоком; чужие поставленные
 * блоки не трогаются.
 */
final class GriefRepair {
    /** Снимок блока до разрушения. */
    private record Snapshot(BlockData data, ItemStack[] contents, String[] signLines) {}

    private record Entry(Location loc, Snapshot snap, long restoreAt) {}

    private final JavaPlugin plugin;
    private final List<Entry> queue = new ArrayList<>();
    private BukkitTask task;
    private int blocksPerSecond = 20;
    /** Накопленная, но ещё не израсходованная доля блока (плавный темп). */
    private double carry;

    GriefRepair(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Снять состояние блоков (они ещё стоят — вызывать из EntityExplodeEvent)
     * и запланировать восстановление.
     */
    void schedule(List<Block> blocks, int delaySeconds, int perSecond) {
        if (blocks == null || blocks.isEmpty()) return;
        blocksPerSecond = Math.max(1, perSecond);
        long at = System.currentTimeMillis() + Math.max(0, delaySeconds) * 1000L;
        for (Block b : blocks) {
            BlockState st = b.getState();
            ItemStack[] contents = null;
            String[] lines = null;
            if (st instanceof TileStateInventoryHolder holder) {
                ItemStack[] c = holder.getInventory().getContents();
                contents = new ItemStack[c.length];
                for (int i = 0; i < c.length; i++) contents[i] = c[i] == null ? null : c[i].clone();
            } else if (st instanceof Sign s) {
                lines = s.getLines().clone();
            }
            queue.add(new Entry(b.getLocation(), new Snapshot(b.getBlockData(), contents, lines), at));
        }
        if (task == null) {
            carry = 0;
            task = new BukkitRunnable() {
                @Override
                public void run() {
                    tick();
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }
    }

    private void tick() {
        if (queue.isEmpty()) {
            if (task != null) {
                task.cancel();
                task = null;
            }
            carry = 0;
            return;
        }
        long now = System.currentTimeMillis();
        carry += blocksPerSecond / 20.0; // блоков за тик → темп «в секунду»
        int budget = (int) carry;
        if (budget <= 0) return; // копим долю
        carry -= budget;
        Iterator<Entry> it = queue.iterator();
        while (it.hasNext() && budget > 0) {
            Entry e = it.next();
            if (e.restoreAt() > now) continue; // ещё не время (очередь может быть немонотонной)
            restore(e);
            it.remove();
            budget--;
        }
    }

    private void restore(Entry e) {
        Block b = e.loc().getBlock();
        Material cur = b.getType();
        // AIR — яма; WATER/LAVA — успела стечь. Всё остальное (чужие блоки) не трогаем.
        if (cur != Material.AIR && cur != Material.WATER && cur != Material.LAVA) return;
        Snapshot s = e.snap();
        b.setBlockData(s.data(), false);
        BlockState st = b.getState();
        if (s.contents() != null && st instanceof TileStateInventoryHolder holder) {
            holder.getInventory().setContents(s.contents());
            st.update(false, false);
        } else if (s.signLines() != null && st instanceof Sign sign) {
            String[] l = s.signLines();
            for (int i = 0; i < 4 && i < l.length; i++) sign.setLine(i, l[i]);
            st.update(false, false);
        }
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        queue.clear();
    }
}
