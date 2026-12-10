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
 * восстановление — через delaySeconds, порциями blocksPerSecond блоков
 * в секунду. Восстанавливается BlockData (состояния), содержимое
 * контейнеров и текст табличек.
 */
final class GriefRepair {
    /** Снимок блока до разрушения. */
    private record Snapshot(BlockData data, ItemStack[] contents, String[] signLines) {}

    private record Entry(Location loc, Snapshot snap, long restoreAt) {}

    private final JavaPlugin plugin;
    private final List<Entry> queue = new ArrayList<>();
    private BukkitTask task;
    private int blocksPerSecond = 20;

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
            task = new BukkitRunnable() {
                @Override
                public void run() {
                    tick();
                }
            }.runTaskTimer(plugin, 20L, 20L);
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        int budget = blocksPerSecond;
        Iterator<Entry> it = queue.iterator();
        while (it.hasNext() && budget > 0) {
            Entry e = it.next();
            if (e.restoreAt() > now) continue; // ещё не время (очередь может быть немонотонной)
            restore(e);
            it.remove();
            budget--;
        }
        if (queue.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void restore(Entry e) {
        Block b = e.loc().getBlock();
        if (b.getType() != Material.AIR) return; // место уже заняли — не трогаем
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
