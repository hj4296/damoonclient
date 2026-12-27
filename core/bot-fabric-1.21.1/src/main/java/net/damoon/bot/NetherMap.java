package net.damoon.bot;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 네더 지도: 지나가며 본 청크를 한 번씩만 훑어 요새·뒤틀린 숲·보루의 위치를 기억하고, 아직 안 본 쪽으로만 탐험함.
 * 네더 구조물은 27x27 청크 구역마다 요새나 보루가 딱 하나씩 있음 → 보루를 본 구역엔 요새가 없으니 다음 구역으로.
 */
public final class NetherMap {
    private static final int R = 8, REGION = 27;
    private final Set<Long> seen = new HashSet<>();
    private final Set<Long> resolved = new HashSet<>();
    public final List<BlockPos> fortress = new ArrayList<>(), warped = new ArrayList<>();
    private double hx, hz;

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
    private static long region(int cx, int cz) { return key(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION)); }

    /** 0.5초마다 새로 보인 청크를 훑음 */
    public void update(Bot bot) {
        if (bot.ticks % 10 != 0) return;
        ClientLevel l = bot.level();
        LocalPlayer p = bot.p();
        int px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4;
        for (int cx = px - R; cx <= px + R; cx++) for (int cz = pz - R; cz <= pz + R; cz++) {
            if (seen.contains(key(cx, cz)) || !l.hasChunk(cx, cz)) continue;
            seen.add(key(cx, cz));
            LevelChunk ch = l.getChunk(cx, cz);
            LevelChunkSection[] secs = ch.getSections();
            for (int i = 0; i < secs.length; i++) {
                LevelChunkSection sec = secs[i];
                int by = l.getSectionYFromSectionIndex(i) << 4;
                if (sec == null || sec.hasOnlyAir() || by < 32 || by > 112) continue;
                if (by >= 48 && add(l, sec, cx, by, cz, s -> s.is(Blocks.NETHER_BRICKS), fortress, 40) && fortress.size() == 1)
                    bot.log("요새 발견! " + fortress.get(0).toShortString());
                if (add(l, sec, cx, by, cz, s -> s.is(Blocks.WARPED_NYLIUM), warped, 24) && warped.size() == 1)
                    bot.log("뒤틀린 숲 발견 (기억해 둠) " + warped.get(0).toShortString());
                if (sec.maybeHas(s -> s.is(Blocks.POLISHED_BLACKSTONE_BRICKS)) && add(l, sec, cx, by, cz, s -> s.is(Blocks.POLISHED_BLACKSTONE_BRICKS), new ArrayList<>(), 0)
                        && resolved.add(region(cx, cz))) bot.log("보루 발견 → 이 구역엔 요새가 없음, 다른 구역으로");
            }
        }
    }

    private static boolean add(ClientLevel l, LevelChunkSection sec, int cx, int by, int cz, Predicate<BlockState> pred, List<BlockPos> out, int gap) {
        if (!sec.maybeHas(pred)) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (!pred.test(sec.getBlockState(x, y, z))) continue;
            m.set((cx << 4) + x, by + y + 1, (cz << 4) + z);
            if (!l.getBlockState(m).isAir() || !l.getBlockState(m.move(0, 1, 0)).isAir()) continue;
            BlockPos b = new BlockPos((cx << 4) + x, by + y, (cz << 4) + z);
            for (BlockPos o : out) if (o.distSqr(b) < (double) gap * gap) return false;
            out.add(b);
            return true;
        }
        return false;
    }

    public static BlockPos nearest(List<BlockPos> list, BlockPos from, Predicate<BlockPos> ok) {
        BlockPos best = null;
        for (BlockPos b : list) if (ok.test(b) && (best == null || b.distSqr(from) < best.distSqr(from))) best = b;
        return best;
    }

    /** 다음 탐험 목적지: 새로 볼 청크가 많고, 가던 방향이고, 앞이 용암 바다가 아닌 쪽 */
    public BlockPos next(Bot bot, boolean forFortress) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        BlockPos best = null;
        double bs = -1e9, bx = 0, bz = 0;
        for (int a = 0; a < 16; a++) {
            double dx = Math.cos(a * Math.PI / 8), dz = Math.sin(a * Math.PI / 8);
            double lava = 0;
            int n = 0;
            for (int d = 16; d <= 96; d += 8) {
                int x = (int) (p.getX() + dx * d), z = (int) (p.getZ() + dz * d);
                if (!l.hasChunk(x >> 4, z >> 4)) break;
                n++;
                if (openLava(l, x, z)) lava++;
            }
            if (n > 0) lava /= n;
            for (int d : new int[]{112, 176}) {
                int gx = (int) (p.getX() + dx * d), gz = (int) (p.getZ() + dz * d);
                double gain = 0;
                for (int cx = (gx >> 4) - 6; cx <= (gx >> 4) + 6; cx++) for (int cz = (gz >> 4) - 6; cz <= (gz >> 4) + 6; cz++) {
                    if (seen.contains(key(cx, cz))) continue;
                    double w = 1;
                    if (forFortress) {
                        if (resolved.contains(region(cx, cz))) w = 0.05;
                        else if (Math.floorMod(cx, REGION) > 24 || Math.floorMod(cz, REGION) > 24) w = 0.5;
                    }
                    gain += w;
                }
                double s = gain / (d + 80) * 100 + (dx * hx + dz * hz) * 12 - lava * 45;
                if (s > bs) { bs = s; best = new BlockPos(gx, 0, gz); bx = dx; bz = dz; }
            }
        }
        hx = bx; hz = bz;
        return best;
    }

    private static boolean openLava(ClientLevel l, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, 31, z);
        if (!BlockUtil.isLava(l.getBlockState(m))) return false;
        for (int y = 32; y < 100; y++) if (!l.getBlockState(m.setY(y)).isAir()) return false;
        return true;
    }
}
