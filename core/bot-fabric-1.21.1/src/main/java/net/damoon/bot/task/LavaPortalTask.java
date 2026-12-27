package net.damoon.bot.task;

import net.damoon.bot.Act;
import net.damoon.bot.BlockUtil;
import net.damoon.bot.Bot;
import net.damoon.bot.Inv;
import net.damoon.bot.Nav;
import net.damoon.bot.Placer;
import net.damoon.bot.Scan;
import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 양동이 포털 (스피드런): 다이아 곡괭이 없이 용암 웅덩이 옆에서 바로 네더 포털을 주조함.
 * 뒤에 조약돌 벽을 세우고, 틀 칸마다 용암을 붓고 옆 칸에 물을 부어 흑요석으로 굳힌 뒤 물을 다시 뜸.
 * 좌표: i = 가로 0~3, j = 높이 0~4 (j=0은 땅에 묻힌 줄), k = 앞뒤 (0 = 틀, 1 = 뒷벽, -2 = 내가 서는 곳)
 */
public class LavaPortalTask extends Task {
    /** 굳히는 순서: {i, j, 물을 부을 칸 i, j} */
    private static final int[][] CELLS = {
            {1, 0, 1, 1}, {2, 0, 2, 1},
            {0, 1, 1, 1}, {0, 2, 1, 2}, {0, 3, 1, 3},
            {3, 1, 2, 1}, {3, 2, 2, 2}, {3, 3, 2, 3},
            {1, 4, 2, 4}, {2, 4, 2, 5}};
    private static final int[][] WALL = {{1, 0}, {2, 0}, {0, 1}, {1, 1}, {2, 1}, {3, 1}, {0, 2}, {1, 2}, {2, 2}, {3, 2},
            {0, 3}, {1, 3}, {2, 3}, {3, 3}, {1, 4}, {2, 4}, {2, 5}};

    private BlockPos base;      // (i=0, j=0, k=0)
    private Direction along, back;
    private static BlockPos lastBase;
    private static Direction lastAlong, lastBack;
    private int cellFails;
    private boolean prepared;
    private BlockPos poured;    // 부어 놓은 물
    private int wait, ticks, stepTicks, lastCell = -1;
    private BlockPos lavaSrc;
    private int lavaTicks, lostTicks;
    private final Set<Long> badLava = new HashSet<>();
    private final Set<Long> badSite = new HashSet<>();
    private final Set<Long> skip = new HashSet<>();
    private final java.util.Map<Long, Integer> tries = new java.util.HashMap<>();
    private String detail = "";

    @Override public String name() { return "양동이 포털"; }
    @Override public String detail() { return detail; }

    private static BlockPos at(BlockPos b, Direction al, Direction bk, int i, int j, int k) { return b.relative(al, i).above(j).relative(bk, k); }
    private BlockPos at(int i, int j, int k) { return at(base, along, back, i, j, k); }

    /** 용암 원천이 10개 넘게 모인 웅덩이 (위가 비어 있는 원천만) */
    public static BlockPos pool(ClientLevel l, BlockPos f, Set<Long> bad) {
        List<BlockPos> src = Scan.find(l, f, 5, l.getMinBuildHeight(), 120,
                s -> s.getFluidState().is(FluidTags.LAVA) && s.getFluidState().isSource(),
                b -> l.getBlockState(b.above()).isAir() && (bad == null || !bad.contains(b.asLong())), 600);
        for (BlockPos c : src) {
            int n = 0;
            for (BlockPos q : src) if (Math.abs(q.getX() - c.getX()) < 8 && Math.abs(q.getZ() - c.getZ()) < 8 && Math.abs(q.getY() - c.getY()) < 3 && ++n >= 11) return c;
        }
        return null;
    }

    public static boolean ready(LocalPlayer p) {
        return Inv.count(p, Items.BUCKET) + Inv.count(p, Items.WATER_BUCKET) + Inv.count(p, Items.LAVA_BUCKET) >= 2
                && Inv.count(p, Inv.throwaway()) >= 24;
    }

    /** 자리 고르기: 파고 메우는 블록 수가 가장 적은 곳 */
    private boolean site(Bot bot, ClientLevel l, BlockPos pool) {
        double best = 1e9;
        LocalPlayer p = bot.p();
        for (int r = 5; r <= 16; r++) for (int a = 0; a < 20; a++) for (int dy = 3; dy >= -2; dy--) {
            double ang = a * Math.PI / 10;
            BlockPos b = pool.offset((int) Math.round(Math.cos(ang) * r), dy, (int) Math.round(Math.sin(ang) * r));
            if (badSite.contains(b.asLong())) continue;
            for (Direction al : new Direction[]{Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}) {
                Direction bk = al.getCounterClockWise();
                double c = cost(l, b, al, bk) + r * 2.2 + Math.sqrt(b.distSqr(p.blockPosition())) * 0.1;
                if (c < best) { best = c; base = b; along = al; back = bk; }
            }
        }
        return best < 100;
    }

    private static double cost(ClientLevel l, BlockPos b, Direction al, Direction bk) {
        double c = 0;
        // 가까이에 액체가 있으면 안 됨
        for (int i = -1; i <= 4; i++) for (int k = -3; k <= 2; k++) for (int j = 0; j <= 5; j++) {
            BlockPos q = at(b, al, bk, i, j, k);
            BlockState s = l.getBlockState(q);
            if (!s.getFluidState().isEmpty() || s.is(Blocks.BEDROCK) || s.is(Blocks.VOID_AIR) || s.is(Blocks.NETHER_PORTAL)) return 1e9;
        }
        for (int i = 0; i <= 3; i++) for (int k = -2; k <= 0; k++) {
            for (int j = 1; j <= (k == -2 ? 3 : 4); j++) if (!l.getBlockState(at(b, al, bk, i, j, k)).getCollisionShape(l, at(b, al, bk, i, j, k)).isEmpty()) c += 1;
            if (l.getBlockState(at(b, al, bk, i, 0, k)).canBeReplaced()) c += 1.5;
        }
        // 모래·자갈은 위에서 쏟아져 내림
        for (int i = 0; i <= 3; i++) for (int k = -2; k <= 0; k++) for (int j = 1; j <= 7; j++) if (BlockUtil.falls(l.getBlockState(at(b, al, bk, i, j, k)))) c += 8;
        return c;
    }

    private boolean obs(ClientLevel l, int i, int j) { return l.getBlockState(at(i, j, 0)).is(Blocks.OBSIDIAN); }

    @Override
    public S tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (l.dimension() != Level.OVERWORLD) return S.DONE;
        if (wait > 0) { wait--; return S.RUNNING; }
        if (++ticks > 20 * 60 * 8) { bot.log("양동이 포털 시간 초과"); return S.FAILED; }
        if (base == null && lastBase != null && lastBase.distSqr(p.blockPosition()) < 60 * 60 && !badSite.contains(lastBase.asLong())) {
            // 만들다 만 틀이 있으면 이어서 (처음부터 다시 만들지 않음)
            int n = 0;
            for (int[] q : CELLS) if (l.getBlockState(at(lastBase, lastAlong, lastBack, q[0], q[1], 0)).is(Blocks.OBSIDIAN)) n++;
            if (n >= 2) { base = lastBase; along = lastAlong; back = lastBack; bot.log("만들던 포털 틀 이어서 (" + n + "/10)"); }
            else lastBase = null;
        }
        if (base == null) {
            BlockPos pool = pool(l, PathExec.feet(p), badLava);
            if (pool == null || !site(bot, l, pool)) { base = null; bot.log("양동이 포털 자리가 없음"); return S.FAILED; }
            bot.log("양동이 포털: 용암 웅덩이 " + pool.toShortString() + " 옆 " + base.toShortString() + "에 주조 (다이아 곡괭이 생략)");
        }
        // 부은 물은 굳자마자 다시 뜸
        if (poured != null) {
            if (!l.getFluidState(poured).is(FluidTags.WATER) || !l.getFluidState(poured).isSource()) { bot.dbg("부은 물 없음: " + poured.toShortString() + " = " + l.getBlockState(poured) + " 물양동이=" + Inv.count(p, Items.WATER_BUCKET)); poured = null; return S.RUNNING; }
            detail = "물 다시 뜨는 중";
            // 물살에 밀리기 전에 바로 뜸. 밀려났으면 길찾기 없이 곧장 다가감
            bot.nav.stop();
            Vec3 vis = seeFluid(bot, poured), w = vis != null ? vis : Vec3.atCenterOf(poured);
            Vec3 st = Vec3.atBottomCenterOf(at(1, 1, -2));
            if (p.getEyePosition().distanceTo(w) > 4.4 || vis == null) {
                bot.ctl.lookYaw(p, st, 10f);
                bot.ctl.fwd = true; bot.ctl.sprint = true;
                if (p.isInWater() || p.horizontalCollision) bot.ctl.jump = true;
            } else if (ObsidianTask.useBucket(bot, Items.BUCKET, w)) wait = 2;
            // 앞을 가린 흙·돌이 있으면 치움
            if (vis == null && p.getEyePosition().distanceTo(w) <= 4.6 && stepTicks > 15) {
                Vec3 front = Vec3.atCenterOf(poured).add(-back.getStepX() * 0.42, 0.33, -back.getStepZ() * 0.42);
                var h = clip(bot, p.getEyePosition(), front);
                BlockPos hb = h.getBlockPos();
                if (h.getType() == HitResult.Type.BLOCK && !l.getBlockState(hb).is(Blocks.OBSIDIAN) && Math.abs(hb.getX() - base.getX()) < 7 && hb.getY() > base.getY() && !hb.equals(poured.relative(back))) { bot.ctl.fwd = false; Act.dig(bot, hb); }
            }
            if (++stepTicks > 400) { poured = null; stepTicks = 0; }
            return S.RUNNING;
        }
        if (l.getBlockState(at(1, 1, 0)).is(Blocks.NETHER_PORTAL)) return S.DONE;
        // 물 양동이 (웅덩이로 오기 전에 챙기지만, 없으면 뜸)
        if (!Inv.has(p, Items.WATER_BUCKET)) {
            // 물이 엉뚱한 칸에 부어졌으면 근처에서 찾아 다시 뜸 (양동이만 남고 포털을 포기하던 문제)
            BlockPos lost = Scan.nearest(l, PathExec.feet(p), 1, base.getY() - 3, base.getY() + 7,
                    s -> s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource(), b -> b.distSqr(base) < 100 && !badWater.contains(b.asLong()));
            if (lost == null || !Inv.has(p, Items.BUCKET) || ++lostTicks > 20 * 20) { bot.log("물 양동이를 잃음"); return S.FAILED; }
            detail = "엉뚱한 곳에 부은 물 다시 뜨는 중";
            if (lostTicks % 40 == 1) bot.dbg("흘린 물 찾음 " + lost.toShortString() + " 거리 " + p.getEyePosition().distanceTo(Vec3.atCenterOf(lost)) + " 내 위치 " + PathExec.feet(p).toShortString());
            Vec3 vis = seeFluid(bot, lost), w = vis != null ? vis : Vec3.atCenterOf(lost);
            if (vis == null && ++hidden > 60) { badWater.add(lost.asLong()); hidden = 0; lostTicks = 0; return S.RUNNING; }
            if (vis == null || p.getEyePosition().distanceTo(w) > 4.4) { if (bot.nav.go(new Goal.Reach(lost, 3.0)) == Nav.R.FAILED) bot.nav.stop(); return S.RUNNING; }
            bot.nav.stop();
            if (ObsidianTask.useBucket(bot, Items.BUCKET, w)) wait = 4;
            return S.RUNNING;
        }
        lostTicks = 0;
        if (!prepared) return prepare(bot, p, l);

        int cell = -1;
        for (int c = 0; c < CELLS.length; c++) if (!obs(l, CELLS[c][0], CELLS[c][1])) { cell = c; break; }
        if (cell == -1) return light(bot, p, l);
        if (cell != lastCell) { lastCell = cell; stepTicks = 0; }
        if (cell > 0) { lastBase = base; lastAlong = along; lastBack = back; }
        if (++stepTicks > 20 * 60) {
            stepTicks = 0;
            bot.log("틀 칸을 못 채움 " + cell + " — " + detail);
            if (++cellFails > 2) { badSite.add(base.asLong()); lastBase = null; return S.FAILED; }
            badLava.clear(); lavaSrc = null; skip.clear(); tries.clear(); prepared = cell > 0 && prepared;
        }
        int[] c = CELLS[cell];
        BlockPos q = at(c[0], c[1], 0);
        BlockState qs = l.getBlockState(q);
        if (qs.getFluidState().is(FluidTags.LAVA) && qs.getFluidState().isSource()) {
            // 용암을 부었으니 바로 옆 칸에 물
            detail = "용암을 물로 굳히는 중 (" + cell + "/10)";
            if (!stand(bot, p)) return S.RUNNING;
            BlockPos w = at(c[2], c[3], 0);
            if (pour(bot, Items.WATER_BUCKET, w)) { poured = w; wait = 2; bot.dbg("물 부음 칸" + cell + " → " + w.toShortString()); }
            return S.RUNNING;
        }
        if (!qs.canBeReplaced()) { Act.dig(bot, q); return S.RUNNING; }
        // 용암이 있으면 부으러, 없으면 뜨러 (빈 양동이를 모두 채워서 옴)
        boolean near = p.distanceToSqr(Vec3.atBottomCenterOf(at(1, 1, -2))) < 9;
        if (Inv.has(p, Items.LAVA_BUCKET) && (near || !Inv.has(p, Items.BUCKET) || 10 - cell <= Inv.count(p, Items.LAVA_BUCKET))) {
            detail = "틀에 용암 붓는 중 (" + (cell + 1) + "/10)";
            if (!stand(bot, p)) return S.RUNNING;
            if (pour(bot, Items.LAVA_BUCKET, q)) wait = 2;
            return S.RUNNING;
        }
        return fetchLava(bot, p, l);
    }

    /** 뒷벽의 앞면을 겨냥해 그 칸에 부음 */
    private boolean pour(Bot bot, net.minecraft.world.item.Item bucket, BlockPos cell) {
        Vec3 aim = Vec3.atCenterOf(cell).add(back.getStepX() * 0.5, 0, back.getStepZ() * 0.5);
        Vec3 eye = bot.p().getEyePosition();
        var hr = clip(bot, eye, aim.add(Vec3.atLowerCornerOf(back.getNormal()).scale(0.2)));
        // 그 칸에 정확히 들어가는 겨냥점 찾기: 뒷벽 → 바닥 → 옆면 (빗나간 채 부으면 물이 기둥 위 같은 엉뚱한 곳에 쏟아짐)
        Vec3 good = null;
        find:
        for (Direction d : new Direction[]{back, Direction.DOWN, along, along.getOpposite(), Direction.UP}) {
            Vec3 n = Vec3.atLowerCornerOf(d.getNormal());
            Vec3 u = d.getAxis() == Direction.Axis.Y ? Vec3.atLowerCornerOf(along.getNormal()) : new Vec3(0, 1, 0);
            Vec3 v = n.cross(u);
            for (double a : new double[]{0, 0.3, -0.3}) for (double b : new double[]{0, 0.3, -0.3}) {
                Vec3 t = Vec3.atCenterOf(cell).add(n.scale(0.5)).add(u.scale(a)).add(v.scale(b));
                if (t.distanceTo(eye) > 4.4) continue;
                var h = clip(bot, eye, t.add(n.scale(0.1)));
                if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().relative(h.getDirection()).equals(cell)) { good = t; hr = h; break find; }
            }
        }
        if (good != null) return ObsidianTask.useBucket(bot, bucket, good);
        {
            // 뒷벽이 비어 있으면 그대로 부으면 다른 데로 새므로 벽부터 세움
            BlockPos wall = cell.relative(back);
            if (flimsy(bot.level(), wall)) { Act.dig(bot, wall); return false; }
            if (bot.level().getBlockState(wall).canBeReplaced()) { skip.remove(wall.asLong()); tries.remove(wall.asLong()); placeOrApproach(bot, bot.p(), wall); return false; }
            BlockPos hb = hr.getBlockPos();
            if (hr.getType() == HitResult.Type.BLOCK && !hb.equals(wall) && !bot.level().getBlockState(hb).is(Blocks.OBSIDIAN) && hb.getY() > base.getY()) { Act.dig(bot, hb); return false; }
            // 조금씩 옆으로 옮겨 보며 겨냥
            bot.ctl.lookAt(bot.p(), aim);
            bot.ctl.sneak = true;
            if (bot.ticks / 10 % 2 == 0) bot.ctl.left = true; else bot.ctl.right = true;
            if (bot.ticks % 40 == 0) bot.dbg("붓기 시야 막힘: " + hr.getBlockPos().toShortString() + " → " + cell.toShortString());
        }
        return false;
    }

    private boolean flimsy(ClientLevel l, BlockPos q) {
        BlockState s = l.getBlockState(q);
        return !s.canBeReplaced() && !s.isFaceSturdy(l, q, back.getOpposite());
    }

    private static net.minecraft.world.phys.BlockHitResult clip(Bot bot, Vec3 a, Vec3 b) {
        return bot.level().clip(new ClipContext(a, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot.p()));
    }

    private boolean stand(Bot bot, LocalPlayer p) {
        BlockPos s = at(1, 1, -2);
        // 틀 가운데 쪽으로 조금 치우쳐 서야 양쪽 끝에 다 닿음
        Vec3 c = Vec3.atBottomCenterOf(s).add(along.getStepX() * 0.3, 0, along.getStepZ() * 0.3);
        double d = Math.hypot(c.x - p.getX(), c.z - p.getZ());
        if (d < 0.35 && Math.abs(p.getY() - s.getY()) < 0.3) { bot.nav.stop(); return true; }
        if (d < 1.6 && Math.abs(p.getY() - s.getY()) < 1.2) {
            bot.nav.stop();
            bot.ctl.lookYaw(p, c, 20f);
            bot.ctl.fwd = true;
            bot.ctl.sneak = d < 0.8;
            if (p.horizontalCollision && p.onGround()) bot.ctl.jump = true;
            return false;
        }
        if (bot.nav.go(new Goal.Block(s.getX(), s.getY(), s.getZ(), false)) == Nav.R.FAILED) { bot.nav.stop(); ticks += 20; }
        return false;
    }

    private S prepare(Bot bot, LocalPlayer p, ClientLevel l) {
        if (p.distanceToSqr(Vec3.atBottomCenterOf(at(1, 1, -2))) > 6 * 6) {
            detail = "포털 자리로 가는 중";
            if (bot.nav.go(new Goal.Near(at(1, 1, -2), 2)) == Nav.R.FAILED) {
                bot.nav.stop(); badSite.add(base.asLong()); base = null;
                if (badSite.size() > 6) return S.FAILED;
            }
            return S.RUNNING;
        }
        if (++stepTicks > 20 * 90) { bot.log("포털 자리 다지기 시간 초과"); return S.FAILED; }
        // 자리 비우기 (위에서부터)
        // (맨 위 물을 다시 뜨려면 틀 위 앞쪽까지 보여야 함 → 5번째 줄도)
        for (int j = 5; j >= 1; j--) for (int k = -2; k <= 0; k++) for (int i = 0; i <= 3; i++) {
            if (k == -2 && j >= 4 || j == 5 && (i == 0 || i == 3 && k == 0)) continue;
            BlockPos q = at(i, j, k);
            if (l.getBlockState(q).canBeReplaced() || l.getBlockState(q).is(Blocks.OBSIDIAN)) continue;
            detail = "포털 자리 비우는 중";
            return digOrApproach(bot, p, q);
        }
        // 바닥 메우기
        for (int k = -2; k <= 0; k++) for (int i = 0; i <= 3; i++) {
            BlockPos q = at(i, 0, k);
            boolean trench = k == 0 && (i == 1 || i == 2);
            if (trench) q = q.below();
            if (!l.getBlockState(q).canBeReplaced()) continue;
            if (trench && !l.getBlockState(at(i, 0, 0)).canBeReplaced()) continue;
            detail = "바닥 메우는 중";
            // 붙일 면이 없는 칸은 나중에 (옆 칸이 채워지면 놓을 수 있음)
            boolean side = false;
            for (Direction d : Direction.values()) if (!l.getBlockState(q.relative(d)).canBeReplaced()) { side = true; break; }
            if (!side) continue;
            if (placeOrApproach(bot, p, q)) return S.RUNNING;
        }
        // 뒷벽
        for (int[] w : WALL) {
            BlockPos q = at(w[0], w[1], 1);
            // 종유석·울타리처럼 면이 꽉 차지 않은 블록은 벽 구실을 못 함 → 캐고 돌로
            if (flimsy(l, q)) { detail = "뒷벽의 " + l.getBlockState(q).getBlock().getName().getString() + " 치우는 중"; return digOrApproach(bot, p, q); }
            if (!l.getBlockState(q).canBeReplaced()) continue;
            detail = "뒷벽 세우는 중";
            if (placeOrApproach(bot, p, q)) return S.RUNNING;
        }
        for (int i = 1; i <= 2; i++) {
            BlockPos q = at(i, 0, 0);
            if (l.getBlockState(q).is(Blocks.OBSIDIAN) || l.getBlockState(q).canBeReplaced()) continue;
            detail = "틀 아랫줄 파는 중";
            return digOrApproach(bot, p, q);
        }
        Act.stopDig(bot);
        prepared = true;
        stepTicks = 0;
        bot.log("포털 거푸집 완성 → 용암 붓기");
        return S.RUNNING;
    }

    private int placeOk;

    /** 자리 안에서는 블록을 놓지 않고 다가감 (치운 자리에 길을 놓고 다시 캐기를 되풀이하던 문제). 길이 없을 때만 5초 동안 허용 */
    private void near(Bot bot, Goal g) {
        boolean was = bot.nav.allowPlace;
        bot.nav.allowPlace = bot.ticks < placeOk || bot.p().distanceToSqr(Vec3.atBottomCenterOf(at(1, 1, -1))) > 64;
        if (bot.nav.go(g) == Nav.R.FAILED) { bot.nav.stop(); if (!bot.nav.allowPlace) placeOk = bot.ticks + 100; }
        bot.nav.allowPlace = was;
    }

    private S digOrApproach(Bot bot, LocalPlayer p, BlockPos q) {
        if (Act.reach(p, new AABB(q)) > 4.2) { near(bot, new Goal.Reach(q, 3.5)); return S.RUNNING; }
        bot.nav.stop();
        Act.dig(bot, q);
        return S.RUNNING;
    }

    /** 놓는 중이면 true, 이 칸은 건너뛰어도 되면 false */
    private boolean placeOrApproach(Bot bot, LocalPlayer p, BlockPos q) {
        if (skip.contains(q.asLong())) return false;
        if (Act.reach(p, new AABB(q)) <= 3.9 && tries.merge(q.asLong(), 1, Integer::sum) > 35) { skip.add(q.asLong()); bot.dbg("못 놓는 칸 건너뜀 " + q.toShortString()); return false; }
        // 내 몸이 그 칸에 겹쳐 있으면 비켜 섬
        if (Act.reach(p, new AABB(q)) > 3.9 || p.getBoundingBox().intersects(new AABB(q))) { near(bot, new Goal.Reach(q, 3.2)); return true; }
        bot.nav.stop();
        int r = Placer.placeAt(bot, q, Inv.throwaway());
        if (r == -1) { // 내 몸이 겹치거나 붙일 면이 없음 → 서는 자리로
            stand(bot, p);
        }
        return r != 1;
    }

    /** 옆에 서서 뜰 수 있는 땅이 있는 용암 (웅덩이 한가운데 것은 못 닿음) */
    private static boolean shore(ClientLevel l, BlockPos b) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 2; dy++) {
            BlockPos q = b.offset(dx, dy, dz);
            if (l.getBlockState(q).isFaceSturdy(l, q, Direction.UP) && l.getBlockState(q.above()).isAir() && l.getBlockState(q.above(2)).isAir()) return true;
        }
        return false;
    }

    private int edge, hidden, lightTries;
    private final Set<Long> badWater = new java.util.HashSet<>();

    /** 그 칸의 물·용암 원천에서 지금 눈에 보이고 닿는 점 (흑요석 위 물은 가운데가 아니라 앞쪽 위가 보임) */
    private static Vec3 seeFluid(Bot bot, BlockPos b) {
        Vec3 eye = bot.p().getEyePosition();
        for (double dy : new double[]{0, 0.33, -0.35}) for (double dx : new double[]{0, -0.42, 0.42}) for (double dz : new double[]{0, -0.42, 0.42}) {
            Vec3 t = Vec3.atCenterOf(b).add(dx, dy, dz);
            if (t.distanceTo(eye) > 4.45) continue;
            var h = bot.level().clip(new ClipContext(eye, t, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, bot.p()));
            if (h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b) || h.getType() == HitResult.Type.MISS && bot.level().getFluidState(b).isSource()) return t;
        }
        return null;
    }


    private Vec3 visibleLava(Bot bot, LocalPlayer p, ClientLevel l) {
        Vec3 eye = p.getEyePosition(), best = null;
        double bd = 4.3;
        for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(eye).offset(-4, -5, -4), BlockPos.containing(eye).offset(4, 1, 4))) {
            var fs = l.getFluidState(b);
            if (!fs.is(FluidTags.LAVA) || !fs.isSource() || b.distSqr(base) <= 9) continue;
            for (double[] o : new double[][]{{0, 0}, {0.35, 0}, {-0.35, 0}, {0, 0.35}, {0, -0.35}}) {
                Vec3 t = Vec3.atCenterOf(b).add(o[0], 0.36, o[1]);
                double d = t.distanceTo(eye);
                if (d >= bd) continue;
                var h = l.clip(new ClipContext(eye, t.add(t.subtract(eye).normalize().scale(0.1)), ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
                if (h.getType() == HitResult.Type.BLOCK && l.getFluidState(h.getBlockPos()).is(FluidTags.LAVA)) { bd = d; best = t; }
            }
        }
        return best;
    }

    private S fetchLava(Bot bot, LocalPlayer p, ClientLevel l) {
        detail = "용암 뜨러 가는 중";
        if (lavaSrc == null || badLava.contains(lavaSrc.asLong()) || !l.getFluidState(lavaSrc).is(FluidTags.LAVA) || !l.getFluidState(lavaSrc).isSource()) {
            lavaSrc = Scan.nearest(l, PathExec.feet(p), 2, base.getY() - 8, base.getY() + 10,
                    s -> s.getFluidState().is(FluidTags.LAVA) && s.getFluidState().isSource(),
                    b -> l.getBlockState(b.above()).isAir() && !badLava.contains(b.asLong()) && b.distSqr(base) > 9 && shore(l, b));
            lavaTicks = 0;
            if (lavaSrc == null) { bot.log("뜰 용암이 없음"); return S.FAILED; }
        }
        if (++lavaTicks > 20 * 12) { badLava.add(lavaSrc.asLong()); bot.nav.stop(); return S.RUNNING; }
        // 지금 자리에서 보이고 닿는 용암이면 아무거나 바로 뜸
        Vec3 aim = visibleLava(bot, p, l);
        if (aim == null) {
            double hd = Math.hypot(lavaSrc.getX() + 0.5 - p.getX(), lavaSrc.getZ() + 0.5 - p.getZ());
            if (hd < 2.6 && p.getY() - lavaSrc.getY() < 3.2 && p.getY() >= lavaSrc.getY() + 0.9 && (p.onGround() || edge > 0)) {
                // 가장자리에 웅크려 붙어 내려다봄 (웅크리면 떨어지지 않음)
                bot.nav.stop();
                bot.ctl.lookYaw(p, Vec3.atCenterOf(lavaSrc), 65f);
                bot.ctl.fwd = true;
                bot.ctl.sneak = true;
                if (++edge > 30) { bot.dbg("용암 못 봄 " + lavaSrc.toShortString() + " 내 위치 " + PathExec.feet(p).toShortString()); badLava.add(lavaSrc.asLong()); edge = 0; }
                return S.RUNNING;
            }
            edge = 0;
            Nav.R r = bot.nav.go(new Goal.Near(lavaSrc.above(), 1.6));
            if (r == Nav.R.FAILED || r == Nav.R.ARRIVED) {
                bot.dbg("용암 못 뜸 " + lavaSrc.toShortString() + " 길=" + r + " 내 위치 " + PathExec.feet(p).toShortString());
                bot.nav.stop(); badLava.add(lavaSrc.asLong());
            }
            return S.RUNNING;
        }
        edge = 0;
        bot.nav.stop();
        // 겨냥선에 다른 용암 원천이 먼저 걸려도 상관없음 (아무 원천이나 뜨면 됨)
        if (ObsidianTask.useBucket(bot, Items.BUCKET, aim)) { wait = 3; lavaSrc = null; }
        return S.RUNNING;
    }

    private S light(Bot bot, LocalPlayer p, ClientLevel l) {
        detail = "포털에 불 붙이는 중";
        if (!stand(bot, p)) return S.RUNNING;
        for (int j = 1; j <= 3; j++) for (int i = 1; i <= 2; i++) if (!l.getBlockState(at(i, j, 0)).getFluidState().isEmpty()) return S.RUNNING;
        if (!Inv.select(p, s -> s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE))) { bot.log("부싯돌과 부시가 없음"); return S.FAILED; }
        BlockPos o = at(1, 0, 0);
        Vec3 hit = Vec3.atCenterOf(o).add(0, 0.5, 0);
        bot.ctl.lookAt(p, hit);
        if (!bot.ctl.aimed(p, 8)) return S.RUNNING;
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, o, false));
        p.swing(InteractionHand.MAIN_HAND);
        if (++lightTries > 12) return S.FAILED;
        wait = 8;
        bot.log("양동이 포털에 불!");
        return S.RUNNING;
    }
}
