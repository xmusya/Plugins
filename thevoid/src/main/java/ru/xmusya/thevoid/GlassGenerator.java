package ru.xmusya.thevoid;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.ChunkGenerator.BiomeGrid;
import org.bukkit.generator.ChunkGenerator.ChunkData;

import java.util.Random;

/**
 * Генератор измерения the_void: плоский мир-решётка из тёмного стекла —
 * слои стекла через 1 блок воздуха (стекло-воздух-стекло...), без мобов,
 * декора и структур. Всё остальное — воздух.
 */
public final class GlassGenerator extends ChunkGenerator {
    private final int layers;
    private final double spawnX;
    private final double spawnY;
    private final double spawnZ;

    public GlassGenerator(int layers, double spawnX, double spawnY, double spawnZ) {
        this.layers = Math.max(1, layers);
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
    }

    @Override
    public ChunkData generateChunkData(World world, Random random, int chunkX, int chunkZ, BiomeGrid biome) {
        ChunkData data = createChunkData(world);
        int min = world.getMinHeight();
        int max = world.getMaxHeight();
        int top = Math.min(2 * layers - 2, max - 1); // последний слой стекла (50 слоёв → y=98)

        // биом the_void на всю колонку (сетка биомов — ячейки 4x4x4)
        for (int y = min; y < max; y += 4)
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    biome.setBiome(x, y, z, Biome.THE_VOID);

        // решётка: стекло на чётных Y (0, 2, ... top), остальное пусто
        int start = Math.max(0, min);
        for (int y = start; y <= top; y += 2)
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++)
                    data.setBlock(x, y, z, Material.TINTED_GLASS);

        return data;
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return new Location(world, spawnX, spawnY, spawnZ, 180f, 0f);
    }
}
