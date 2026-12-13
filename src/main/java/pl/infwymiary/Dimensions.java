package pl.infwymiary;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Heightmap;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeWorldConfig;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

public final class Dimensions {
    /** Klucze: "p|wymiar|x|y|z" = tekst portalu, "d|tekst" = otwarty wymiar, "a|..." = wysokość portalu powrotnego. */
    private static final java.util.Properties DATA = new java.util.Properties();
    private static final Queue<Runnable> QUEUE = new ArrayDeque<>();
    private static final Map<String, Integer> THEMES = Map.of(
            "library", Terrain.LIBRARY, "ant", Terrain.CHECKER, "red", Terrain.HILLS, "basic", Terrain.FLAT,
            "isolation", Terrain.ISOLATION, "sponge", Terrain.CAVES, "candy", Terrain.HILLS, "slime", Terrain.SHAPES);
    private static MinecraftServer server;
    private static int ticks;

    public static void queue(Runnable task) {
        QUEUE.add(task);
    }

    private static Path file() {
        return server.getSavePath(WorldSavePath.ROOT).resolve("infwymiary.properties");
    }

    public static void load(MinecraftServer started) {
        server = started;
        DATA.clear();
        if (Files.exists(file())) {
            try (Reader reader = Files.newBufferedReader(file(), StandardCharsets.UTF_8)) {
                DATA.load(reader);
            } catch (IOException e) {
                throw new IllegalStateException("Nie można odczytać " + file(), e);
            }
        }
        // Fantasy nie przywraca wymiarów samo, więc otwieramy je po każdym starcie.
        for (String key : DATA.stringPropertyNames()) {
            if (key.startsWith("d|")) open(key.substring(2));
        }
    }

    private static void save() {
        try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
            DATA.store(writer, "InfWymiary");
        } catch (IOException e) {
            throw new IllegalStateException("Nie można zapisać " + file(), e);
        }
    }

    public static void clear() {
        QUEUE.clear();
        DATA.clear();
        server = null;
    }

    /** Ten sam tekst = ten sam numer wymiaru (0 .. 2147483647). */
    public static int number(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return java.nio.ByteBuffer.wrap(hash).getInt() & 0x7fffffff;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ServerWorld open(String text) {
        int number = number(text);
        String theme = THEMES.containsKey(text) ? text : "";
        java.util.Random random = new java.util.Random(number * 31L + 7);

        Registry<Biome> registry = server.getRegistryManager().getOrThrow(RegistryKeys.BIOME);
        // Połowa wymiarów dostaje własne biomy z losowymi kolorami nieba, mgły, wody i trawy.
        String namespace = random.nextBoolean() ? InfMod.ID : "minecraft";
        List<RegistryEntry.Reference<Biome>> biomes = registry.streamEntries()
                .filter(e -> e.registryKey().getValue().getNamespace().equals(namespace))
                .sorted(java.util.Comparator.comparing(e -> e.registryKey().getValue().toString()))
                .toList();
        RegistryEntry<Biome> biome = biomes.get(random.nextInt(biomes.size()));

        List<RegistryKey<DimensionType>> types = List.of(DimensionTypes.OVERWORLD, DimensionTypes.OVERWORLD,
                DimensionTypes.THE_NETHER, DimensionTypes.THE_END);
        RegistryKey<DimensionType> type = theme.isEmpty() ? types.get(random.nextInt(types.size())) : DimensionTypes.OVERWORLD;

        InfGenerator generator = new InfGenerator(number, THEMES.getOrDefault(text, -1), theme, biome);
        RuntimeWorldConfig config = new RuntimeWorldConfig()
                .setDimensionType(type)
                .setDifficulty(Difficulty.NORMAL)
                .setGenerator(generator)
                .setSeed(number);
        return Fantasy.get(server).getOrOpenPersistentWorld(Identifier.of(InfMod.ID, "dim_" + number), config).asWorld();
    }

    private static ServerWorld world(String id) {
        return server.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(id)));
    }

    private static String portalKey(World world, BlockPos pos) {
        return "p|" + world.getRegistryKey().getValue() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public static String link(ServerWorld world, BlockPos pos) {
        return DATA.getProperty(portalKey(world, pos));
    }

    /** Przypisuje tekst do wszystkich połączonych bloków portalu. */
    public static void linkPortal(ServerWorld world, BlockPos start, String text) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start.toImmutable()));
        while (!todo.isEmpty() && seen.size() < 512) {
            BlockPos pos = todo.poll();
            if (!world.getBlockState(pos).isOf(Blocks.NETHER_PORTAL) || !seen.add(pos)) continue;
            DATA.setProperty(portalKey(world, pos), text);
            for (Direction direction : Direction.values()) todo.add(pos.offset(direction));
        }
        if (!text.startsWith("@")) {
            DATA.setProperty("d|" + text, "1");
            open(text);
        }
        save();
    }

    public static void use(ServerPlayerEntity player, String target) {
        if (target.startsWith("@")) {
            // Portal powrotny: "@wymiar|x|y|z"
            String[] p = target.substring(1).split("\\|");
            ServerWorld world = world(p[0]);
            if (world == null) world = server.getOverworld();
            teleport(player, world, new Vec3d(Integer.parseInt(p[1]) + 0.5, Integer.parseInt(p[2]), Integer.parseInt(p[3]) + 0.5));
        } else {
            warp(player, target);
        }
    }

    public static void warp(ServerPlayerEntity player, String text) {
        DATA.setProperty("d|" + text, "1");
        ServerWorld from = player.getEntityWorld();
        BlockPos source = player.getBlockPos();
        ServerWorld target = open(text);

        String arrival = "a|" + number(text) + "|" + source.getX() + "|" + source.getZ();
        int x = source.getX(), z = source.getZ();
        int y;
        if (DATA.containsKey(arrival)) {
            y = Integer.parseInt(DATA.getProperty(arrival));
        } else {
            target.getChunk(x >> 4, z >> 4);
            y = target.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
            if (y <= target.getBottomY() + 1) y = 100;
            y = Math.min(y, 120);
            DATA.setProperty(arrival, Integer.toString(y));
        }
        // Stajemy dwa bloki przed portalem powrotnym, żeby nie wrócić od razu.
        BlockPos portal = new BlockPos(x, y, z - 2);
        if (!target.getBlockState(portal.up()).isOf(Blocks.NETHER_PORTAL)) {
            buildReturnPortal(target, portal);
            linkPortal(target, portal.up(), "@" + from.getRegistryKey().getValue() + "|"
                    + source.getX() + "|" + source.getY() + "|" + source.getZ());
        }
        save();
        teleport(player, target, new Vec3d(x + 0.5, y + 1, z + 0.5));
    }

    private static void buildReturnPortal(ServerWorld world, BlockPos base) {
        int flags = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
        for (int dx = -2; dx <= 3; dx++) {
            for (int dz = -1; dz <= 3; dz++) {
                world.setBlockState(base.add(dx, 0, dz), Blocks.OBSIDIAN.getDefaultState(), flags);
                for (int dy = 1; dy <= 4; dy++) {
                    world.setBlockState(base.add(dx, dy, dz), Blocks.AIR.getDefaultState(), flags);
                }
            }
        }
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = 1; dy <= 4; dy++) {
                boolean frame = dx == -1 || dx == 2 || dy == 4;
                world.setBlockState(base.add(dx, dy, 0), frame ? Blocks.OBSIDIAN.getDefaultState()
                        : Blocks.NETHER_PORTAL.getDefaultState().with(Properties.HORIZONTAL_AXIS, Direction.Axis.X), flags);
            }
        }
    }

    private static void teleport(ServerPlayerEntity player, ServerWorld world, Vec3d pos) {
        player.teleportTo(new TeleportTarget(world, pos, Vec3d.ZERO, player.getYaw(), player.getPitch(), TeleportTarget.NO_OP));
        player.resetPortalCooldown();
    }

    public static void tick(MinecraftServer ticking) {
        Runnable task;
        while ((task = QUEUE.poll()) != null) task.run();

        if (++ticks % 10 != 0) return;
        boolean changed = false;
        for (String key : new ArrayList<>(DATA.stringPropertyNames())) {
            if (!key.startsWith("p|")) continue;
            String[] p = key.split("\\|");
            ServerWorld world = world(p[1]);
            int x = Integer.parseInt(p[2]), y = Integer.parseInt(p[3]), z = Integer.parseInt(p[4]);
            if (world == null || !world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) continue;
            if (!world.getBlockState(new BlockPos(x, y, z)).isOf(Blocks.NETHER_PORTAL)) {
                DATA.remove(key);
                changed = true;
                continue;
            }
            // Kolorowy pył zamiast nowych bloków: działa też bez moda u klienta.
            int color = number(DATA.getProperty(key)) & 0xffffff;
            world.spawnParticles(new DustParticleEffect(color, 1.5f), x + 0.5, y + 0.5, z + 0.5, 3, 0.35, 0.35, 0.35, 0);
        }
        if (changed) save();
    }
}
