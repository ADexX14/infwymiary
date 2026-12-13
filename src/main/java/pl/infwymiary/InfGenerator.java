package pl.infwymiary;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.FixedBiomeSource;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.Blender;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.noise.NoiseConfig;

import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

public class InfGenerator extends ChunkGenerator {
    public static final MapCodec<InfGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.LONG.fieldOf("seed").forGetter(g -> g.seed),
            Codec.INT.fieldOf("mode").forGetter(g -> g.mode),
            Codec.STRING.fieldOf("theme").forGetter(g -> g.theme),
            Biome.REGISTRY_CODEC.fieldOf("biome").forGetter(g -> g.biome)
    ).apply(i, InfGenerator::new));

    private final long seed;
    private final int mode;
    private final String theme;
    private final RegistryEntry<Biome> biome;
    private final Terrain terrain;
    private final BlockState[] palette = new BlockState[5];

    public InfGenerator(long seed, int mode, String theme, RegistryEntry<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.seed = seed;
        this.mode = mode;
        this.theme = theme;
        this.biome = biome;
        this.terrain = new Terrain(seed, mode);

        // Wszystkie pełne bloki z gry, bez bloków z danymi (skrzynie itp.) i spadających.
        List<BlockState> blocks = Registries.BLOCK.stream()
                .filter(b -> Registries.BLOCK.getId(b).getNamespace().equals("minecraft"))
                .filter(b -> !(b instanceof FallingBlock))
                .map(b -> b.getDefaultState())
                .filter(s -> s.isOpaqueFullCube() && !s.hasBlockEntity())
                .filter(s -> !s.isOf(Blocks.BEDROCK))
                .sorted(Comparator.comparing(s -> Registries.BLOCK.getId(s.getBlock()).toString()))
                .toList();
        Random random = new Random(seed);
        palette[Terrain.AIR] = Blocks.AIR.getDefaultState();
        for (int m = Terrain.MAIN; m <= Terrain.ACCENT; m++) {
            palette[m] = blocks.get(random.nextInt(blocks.size()));
        }
        palette[Terrain.FLUID] = (random.nextInt(4) == 0 ? Blocks.LAVA : Blocks.WATER).getDefaultState();

        switch (theme) {
            case "library" -> set(Blocks.BOOKSHELF, Blocks.OAK_PLANKS, Blocks.GLOWSTONE);
            case "ant" -> set(Blocks.DIRT, Blocks.WHITE_CONCRETE, Blocks.BLACK_CONCRETE);
            case "red" -> set(Blocks.RED_CONCRETE, Blocks.REDSTONE_BLOCK, Blocks.RED_WOOL);
            case "basic" -> set(Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.DIRT);
            case "isolation" -> set(Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.DIRT);
            case "sponge" -> set(Blocks.SPONGE, Blocks.WET_SPONGE, Blocks.SPONGE);
            case "candy" -> set(Blocks.PINK_CONCRETE, Blocks.WHITE_WOOL, Blocks.MAGENTA_GLAZED_TERRACOTTA);
            case "slime" -> set(Blocks.SLIME_BLOCK, Blocks.SLIME_BLOCK, Blocks.HONEYCOMB_BLOCK);
            default -> { }
        }
    }

    private void set(net.minecraft.block.Block main, net.minecraft.block.Block top, net.minecraft.block.Block accent) {
        palette[Terrain.MAIN] = main.getDefaultState();
        palette[Terrain.TOP] = top.getDefaultState();
        palette[Terrain.ACCENT] = accent.getDefaultState();
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> getCodec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<Chunk> populateNoise(Blender blender, NoiseConfig noiseConfig, StructureAccessor structures, Chunk chunk) {
        Heightmap floor = chunk.getHeightmap(Heightmap.Type.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getHeightmap(Heightmap.Type.WORLD_SURFACE_WG);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = chunk.getPos().getStartX() + dx;
                int z = chunk.getPos().getStartZ() + dz;
                for (int y = 1; y <= Terrain.MAX_Y; y++) {
                    int material = terrain.material(x, y, z);
                    if (material == Terrain.AIR) continue;
                    BlockState state = palette[material];
                    chunk.setBlockState(pos.set(x, y, z), state);
                    floor.trackUpdate(dx, y, dz, state);
                    surface.trackUpdate(dx, y, dz, state);
                }
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public VerticalBlockSample getColumnSample(int x, int z, HeightLimitView world, NoiseConfig noiseConfig) {
        BlockState[] column = new BlockState[world.getHeight()];
        for (int i = 0; i < column.length; i++) {
            column[i] = palette[terrain.material(x, world.getBottomY() + i, z)];
        }
        return new VerticalBlockSample(world.getBottomY(), column);
    }

    @Override
    public int getHeight(int x, int z, Heightmap.Type heightmap, HeightLimitView world, NoiseConfig noiseConfig) {
        for (int y = Terrain.MAX_Y; y >= 1; y--) {
            if (terrain.material(x, y, z) != Terrain.AIR) return y + 1;
        }
        return world.getBottomY();
    }

    @Override
    public void generateFeatures(StructureWorldAccess world, Chunk chunk, StructureAccessor structures) {
        // Część losowych wymiarów (bez motywu) dostaje drzewa, rudy i jeziora ze swojego biomu.
        if (theme.isEmpty() && (mode == -1) && terrain.rand(9, 0, 0) < 0.6) {
            super.generateFeatures(world, chunk, structures);
        }
    }

    @Override
    public void carve(ChunkRegion region, long seed, NoiseConfig noiseConfig, BiomeAccess biomeAccess, StructureAccessor structures, Chunk chunk) {
    }

    @Override
    public void buildSurface(ChunkRegion region, StructureAccessor structures, NoiseConfig noiseConfig, Chunk chunk) {
    }

    @Override
    public void populateEntities(ChunkRegion region) {
    }

    @Override
    public int getWorldHeight() {
        return 256;
    }

    @Override
    public int getSeaLevel() {
        return terrain.seaLevel();
    }

    @Override
    public int getMinimumY() {
        return 0;
    }

    @Override
    public void appendDebugHudText(List<String> text, NoiseConfig noiseConfig, BlockPos pos) {
        text.add("InfWymiary seed: " + seed);
    }
}
