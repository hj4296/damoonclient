package net.damoon.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * 스피드런용 시드 고르기 (필터드 시드): 무작위 시드 중에서 네더 요새·뒤틀린 숲·엔드 요새가 가까운 것만 고름.
 * 봇에게 위치는 알려주지 않음 — 시드 번호만 로그에 남김.
 */
public final class SeedFinder {
    private SeedFinder() {}

    public static void run(Bot bot, int want) {
        MinecraftServer sv = bot.mc().getSingleplayerServer();
        if (sv == null) { bot.log("시드 찾기: 월드 안에서만"); return; }
        Thread t = new Thread(() -> {
            try { search(bot, sv, want); } catch (Throwable e) { bot.log("시드 찾기 오류: " + e); }
        }, "seed-finder");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void search(Bot bot, MinecraftServer sv, int want) {
        var reg = sv.registryAccess();
        var noises = reg.lookupOrThrow(Registries.NOISE);
        var sets = reg.lookupOrThrow(Registries.STRUCTURE_SET);
        var og = (NoiseBasedChunkGenerator) sv.overworld().getChunkSource().getGenerator();
        var ng = (NoiseBasedChunkGenerator) sv.getLevel(Level.NETHER).getChunkSource().getGenerator();
        var os = og.generatorSettings().value();
        var ns = ng.generatorSettings().value();
        var fort = (RandomSpreadStructurePlacement) sets.getOrThrow(BuiltinStructureSets.NETHER_COMPLEXES).value().placement();
        var ring = (ConcentricRingsStructurePlacement) sets.getOrThrow(BuiltinStructureSets.STRONGHOLDS).value().placement();
        var rnd = new java.security.SecureRandom();
        int found = 0, tried = 0;
        while (found < want && bot.mc().getSingleplayerServer() == sv) {
            long seed = rnd.nextLong() >>> 16;
            tried++;
            // 싼 검사부터: 원점(시작 지점은 거의 원점 근처) 가까이에 네더 요새가 있는지
            if (fortress(fort, seed, 0, 0) > 190) continue;
            var osm = RandomState.create(os, noises, seed).sampler();
            BlockPos sp = osm.findSpawnPosition();
            int nx = sp.getX() / 8, nz = sp.getZ() / 8;
            double fd = fortress(fort, seed, nx, nz);
            if (fd > 150) continue;
            // 시작 지점은 숲·평원 (나무·동물)
            int land = 0, wood = 0;
            for (int dx = -96; dx <= 96; dx += 48) for (int dz = -96; dz <= 96; dz += 48) {
                var b = og.getBiomeSource().getNoiseBiome((sp.getX() + dx) >> 2, 18, (sp.getZ() + dz) >> 2, osm);
                boolean w = b.is(Biomes.FOREST) || b.is(Biomes.BIRCH_FOREST) || b.is(Biomes.FLOWER_FOREST) || b.is(Biomes.TAIGA) || b.is(Biomes.OLD_GROWTH_BIRCH_FOREST);
                if (w) wood++;
                if (w || b.is(Biomes.PLAINS) || b.is(Biomes.SUNFLOWER_PLAINS) || b.is(Biomes.SAVANNA) || b.is(Biomes.MEADOW)) land++;
            }
            if (land < 18 || wood < 5) continue;
            var nsm = RandomState.create(ns, noises, seed).sampler();
            double wd = 1e9;
            int wx = 0, wz = 0;
            for (int dx = -128; dx <= 128; dx += 16) for (int dz = -128; dz <= 128; dz += 16) {
                double d = Math.hypot(dx, dz);
                if (d < wd && d <= 130 && warped(ng, nsm, nx + dx, nz + dz)) { wd = d; wx = nx + dx; wz = nz + dz; }
            }
            if (wd > 130) continue;
            int area = 0;
            for (int dx = -64; dx <= 64; dx += 16) for (int dz = -64; dz <= 64; dz += 16) if (warped(ng, nsm, wx + dx, wz + dz)) area++;
            if (area < 22) continue;
            // 포털 → 네더 요새 길이 대부분 뒤틀린 숲 (피글린·호글린이 안 나오고, 가면서 진주를 모음)
            double[] fp = new double[2];
            fortress(fort, seed, nx, nz, fp);
            int on = 0, all = 0;
            for (int i = 0; i <= 16; i++) for (int o = -24; o <= 24; o += 24) {
                double t = i / 16.0, len = Math.max(1, Math.hypot(fp[0] - nx, fp[1] - nz));
                all++;
                if (warped(ng, nsm, (int) (nx + (fp[0] - nx) * t - (fp[1] - nz) / len * o), (int) (nz + (fp[1] - nz) * t + (fp[0] - nx) / len * o))) on++;
            }
            if (on < all * 0.6) continue;
            // 엔드 요새 (가장 비싼 검사라 마지막)
            var st = og.createState(sets, RandomState.create(os, noises, seed), seed);
            st.ensureStructuresGenerated();
            double sd = 1e9;
            var ps = st.getRingPositionsFor(ring);
            if (ps != null) for (ChunkPos c : ps) sd = Math.min(sd, Math.hypot(c.getMiddleBlockX() - sp.getX(), c.getMiddleBlockZ() - sp.getZ()));
            if (sd > 1500) continue;
            found++;
            bot.log(String.format("시드 %d 숲길 " + on * 100 / all + "%% 네더요새 %.0f 뒤틀린숲 %.0f(넓이 %d) 엔드요새 %.0f 나무 %d", seed, fd, wd, area, sd, wood));
        }
        bot.log("시드 찾기 끝: " + tried + "개 중 " + found + "개");
    }

    private static boolean warped(NoiseBasedChunkGenerator g, net.minecraft.world.level.biome.Climate.Sampler s, int x, int z) {
        return g.getBiomeSource().getNoiseBiome(x >> 2, 16, z >> 2, s).is(Biomes.WARPED_FOREST);
    }

    /** 네더 구조물 칸마다 요새(가중치 2) 또는 보루(3) */
    private static double fortress(RandomSpreadStructurePlacement pl, long seed, int x, int z) { return fortress(pl, seed, x, z, null); }

    private static double fortress(RandomSpreadStructurePlacement pl, long seed, int x, int z, double[] at) {
        double best = 1e9;
        int sp = pl.spacing(), cx = Math.floorDiv(x >> 4, sp), cz = Math.floorDiv(z >> 4, sp);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            ChunkPos c = pl.getPotentialStructureChunk(seed, (cx + i) * sp, (cz + j) * sp);
            WorldgenRandom r = new WorldgenRandom(new LegacyRandomSource(0L));
            r.setLargeFeatureSeed(seed, c.x, c.z);
            if (r.nextInt(5) >= 2) continue;
            double d = Math.hypot(c.getMiddleBlockX() - x, c.getMiddleBlockZ() - z);
            if (d < best) { best = d; if (at != null) { at[0] = c.getMiddleBlockX(); at[1] = c.getMiddleBlockZ(); } }
        }
        return best;
    }
}
