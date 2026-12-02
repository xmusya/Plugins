package ru.xmusya.thevoid;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * Портал в the_void: рамка 4x5 из обсидиана (нижний ряд — на уровне пола,
 * т.е. заменяет верхний слой стекла), окно 2x3 из NETHER_PORTAL (светится
 * в темноте). База (anchor) — левый нижний угол рамки, она постоянна;
 * текущая позиция = anchor + случайный офсет («случайные координаты»).
 *
 * Блоки можно убрать (place/remove): если портал не в поле зрения игрока —
 * рамки нет, зайти нельзя; стоит только когда плагин его вернул.
 */
public final class VoidPortal {
    public static final int FRAME_W = 4;
    public static final int FRAME_H = 5;
    public static final int INNER_W = 2;
    public static final int INNER_H = 3;

    private final World world;
    private final int ax;
    private final int ay;
    private final int az;
    private int ox;
    private int oz;
    private boolean placed;

    public VoidPortal(World world, int ax, int ay, int az) {
        this.world = world;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
        this.placed = false;
    }

    public int baseX() { return ax + ox; }
    public int baseY() { return ay; }
    public int baseZ() { return az + oz; }
    public int offX() { return ox; }
    public int offZ() { return oz; }
    public boolean isPlaced() { return placed; }

    /** Сдвигает «дом» портала (самолет блоков при этом не трогает). */
    public void setOffset(int dx, int dz) {
        ox = dx;
        oz = dz;
    }

    /** Ставит рамку в текущей позиции (если её ещё нет). */
    public void place() {
        if (placed) return;
        write(true);
        placed = true;
    }

    /** Убирает рамку (возвращает верхний слой стекла и воздух). */
    public void remove() {
        if (!placed) return;
        write(false);
        placed = false;
    }

    private void write(boolean on) {
        int bx = baseX();
        int bz = baseZ();
        for (int i = 0; i < FRAME_W; i++) {
            for (int j = 0; j < FRAME_H; j++) {
                boolean inner = i >= 1 && i <= INNER_W && j >= 1 && j <= INNER_H;
                Material m;
                if (on) {
                    m = inner ? Material.NETHER_PORTAL : Material.OBSIDIAN;
                } else {
                    // нижний ряд — это пол (верхний слой стекла), остальное воздух
                    m = (j == 0) ? Material.TINTED_GLASS : Material.AIR;
                }
                world.getBlockAt(bx + i, ay + j, bz).setType(m, false);
            }
        }
    }

    /** Центр окна портала — точка для проверки поля зрения. */
    public Location center() {
        return new Location(world, baseX() + 2.0, ay + 2.5, baseZ() + 0.5);
    }

    /** Попали ли ноги игрока в окно портала (2x3 у базы). */
    public boolean containsFeet(Location l) {
        if (!placed) return false;
        double x = l.getX() - baseX();
        double y = l.getY() - ay;
        double z = l.getZ() - baseZ();
        return x >= 1 && x < 1 + INNER_W
                && y >= 1 && y < 1 + INNER_H
                && z >= 0 && z < 1;
    }
}
