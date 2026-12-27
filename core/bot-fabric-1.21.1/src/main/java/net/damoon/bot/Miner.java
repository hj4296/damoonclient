package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 블록 캐서 모으기: 원하는 블록을 찾아가서 캐고, 떨어진 아이템을 주움.
 * 나무·돌·광석·엔드 돌 모으기에 공통으로 씀.
 */
public final class Miner {
    public enum R { RUNNING, DONE, FAILED }

    private final Predicate<BlockState> block;
    private final Predicate<ItemStack> item;
    private final int want;
    private final boolean needTool;
    private BlockPos target, digTarget;
    private int scanTick, noFind, targetTicks;
    private final Set<Long> bad = new HashSet<>();
    private int wetDigTicks;
    // 포기한 블록·쫓기 시작한 때는 Miner를 새로 만들어도 기억 (5분)
    private static final java.util.Map<Long, Integer> globalBad = new java.util.HashMap<>();
    private static final java.util.Map<Long, Integer> chaseStart = new java.util.HashMap<>();
    private static int nowTicks;
    public int radius = 24;
    /** 이 높이보다 아래는 안 캠 (예: 발밑 엔드 돌만 캐서 섬에 구멍 뚫지 않게) */
    public int minY = Integer.MIN_VALUE;
    public String info = "";
    // 줍지 못하는 아이템은 Miner를 새로 만들어도 계속 무시 (처음 본 시각 기준 8초) — 매 틱 새로 만들어져 영원히 쫓던 문제
    private static final Set<Integer> ignoreDrops = new HashSet<>();
    private static final java.util.Map<Integer, Integer> dropTime = new java.util.HashMap<>();

    public Miner(Predicate<BlockState> block, Predicate<ItemStack> item, int want, boolean needTool) {
        this.block = block;
        this.item = item;
        this.want = want;
        this.needTool = needTool;
    }

    public R tick(Bot bot) {
        bot.trace = "miner";
        nowTicks = bot.ticks;
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        int have = Inv.count(p, item);
        if (have >= want) {
            Act.stopDig(bot);
            return R.DONE;
        }
        // 1) 떨어진 아이템 줍기
        ItemEntity drop = null;
        double dd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (e instanceof ItemEntity ie && item.test(ie.getItem()) && !ignoreDrops.contains(ie.getId())) {
                double d = ie.distanceTo(p);
                if (d < 12 && d < dd && Math.abs(ie.getY() - p.getY()) < 4) { dd = d; drop = ie; }
            }
        }
        if (drop != null) {
            bot.trace = "miner-drop";
            if (dropTime.size() > 500) dropTime.clear();
            if (ignoreDrops.size() > 500) ignoreDrops.clear();
            int first = dropTime.computeIfAbsent(drop.getId(), k -> bot.ticks);
            if (bot.ticks - first > 20 * 8 || bot.ticks < first) {
                ignoreDrops.add(drop.getId());
            } else {
                info = "아이템 줍는 중 (" + have + "/" + want + ")";
                Act.stopDig(bot);
                Nav.R r = dd < 2.5 ? Nav.R.ARRIVED : bot.nav.go(new Goal.Near(drop.blockPosition(), 1.0));
                if (r == Nav.R.FAILED) { bot.nav.stop(); ignoreDrops.add(drop.getId()); }
                if (r == Nav.R.ARRIVED) {
                    // 가까우면 아이템 쪽으로 직접 걸어감
                    bot.nav.stop();
                    bot.ctl.lookYaw(p, drop.position(), 30f);
                    bot.ctl.fwd = dd > 0.3;
                    if (drop.getY() > p.getY() + 0.6 && p.onGround()) bot.ctl.jump = true;
                }
                return R.RUNNING;
            }
        }
        // 2) 캘 블록 찾기
        if (target != null && !block.test(l.getBlockState(target))) {
            chaseStart.remove(target.asLong());
            target = null;
        }
        // 한 블록을 실제 시간으로 45초 넘게 쫓았으면 포기 (Miner가 새로 만들어져도 이어서 셈 — 물 건너 광석을 몇 분씩 쫓던 문제)
        boolean chasedTooLong = false;
        if (target != null) {
            int since = chaseStart.computeIfAbsent(target.asLong(), k -> bot.ticks);
            if (bot.ticks - since > 20 * 45 || bot.ticks < since) chasedTooLong = true;
        }
        if (target == null || ++targetTicks > 20 * 30 || chasedTooLong) {
            // (목표도 비워야 함: 표시만 하고 두면 다음 틱부터 같은 블록을 또 캐며 다시 찾기(10번에 1번)를 몇 분씩 미룸)
            if (target != null) { bad.add(target.asLong()); globalBad.put(target.asLong(), bot.ticks + 20 * 300); chaseStart.remove(target.asLong()); target = null; digTarget = null; Act.stopDig(bot); }
            if (chaseStart.size() > 2000) chaseStart.clear();
            targetTicks = 0;
            bot.trace = "miner-scan";
            if (scanTick-- > 0) return R.RUNNING;
            scanTick = 10;
            target = find(p, l);
            if (target == null) {
                info = "캘 블록을 못 찾음";
                return ++noFind > failAfter ? R.FAILED : R.RUNNING;
            }
            noFind = 0;
        }
        info = "캐는 중 (" + have + "/" + want + ")";
        double reach = Act.reach(p, new net.minecraft.world.phys.AABB(target));
        info = "캐는 중 (" + have + "/" + want + ") 거리 " + String.format("%.1f", reach);
        bot.trace = "miner-reach " + target.toShortString();
        // 손이 닿을락 말락 하면 캐기·다가가기가 번갈아 바뀌며 캐던 것이 계속 처음부터 → 한 번 캐기 시작하면 조금 더 멀어도 계속 캠
        if (reach <= (target.equals(digTarget) ? 5.2 : 4.8)) {
            digTarget = target;
            bot.trace = "miner-dig";
            bot.nav.stop();
            // 물속에서 캐는 중이면 (아주 느림) 8초 넘으면 이 블록은 포기
            if (p.isUnderWater()) {
                if (++wetDigTicks > 20 * 8) { bad.add(target.asLong()); target = null; digTarget = null; wetDigTicks = 0; Act.stopDig(bot); return R.RUNNING; }
            } else wetDigTicks = 0;
            // 시야를 가리는 블록(잎 등)이 있으면 그것부터 부숨
            BlockPos dig = target;
            net.minecraft.world.phys.BlockHitResult hr = l.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), Vec3.atCenterOf(target),
                    net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (hr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && !hr.getBlockPos().equals(target)) {
                BlockPos h = hr.getBlockPos();
                BlockState hs = l.getBlockState(h);
                if (BlockUtil.breakable(l, h.getX(), h.getY(), h.getZ(), hs) && !BlockUtil.fluidNear(l, h.getX(), h.getY(), h.getZ(), true)) dig = h;
            }
            if (!Act.dig(bot, dig)) bad.add(target.asLong());
            return R.RUNNING;
        }
        digTarget = null;
        Act.stopDig(bot);
        Nav.R r = bot.nav.go(new Goal.Reach(target, 3.6));
        if (r == Nav.R.FAILED) {
            bad.add(target.asLong());
            target = null;
            bot.nav.stop();
        }
        return R.RUNNING;
    }

    private boolean canSee(ClientLevel l, LocalPlayer p, BlockPos b) {
        for (Direction d : Direction.values()) {
            BlockPos n = b.relative(d);
            BlockState s = l.getBlockState(n);
            if (BlockUtil.passable(l, n.getX(), n.getY(), n.getZ(), s) || s.isAir()) return true;
        }
        return false;
    }

    /** 위아래로 몇 칸까지 찾을지 */
    public int below = 8, above = 10;
    public int chunks = 2;
    /** 광맥 크기까지 따져 고름. 이 깊이보다 10칸 넘게 위인데 근처가 빈약하면 못 찾은 것으로 봐서 더 깊이 내려가게 함 */
    public int deepY = Integer.MIN_VALUE;
    /** 몇 번 연속 못 찾으면 실패로 볼지 (탐험 중 다시 볼 땐 빨리) */
    public int failAfter = 6;

    private BlockPos find(LocalPlayer p, ClientLevel l) {
        BlockPos c = PathExec.feet(p);
        int lo = Math.max(minY, c.getY() - below), hi = c.getY() + above;
        java.util.List<BlockPos> cands = Scan.find(l, c, chunks, lo, hi, block, q -> !bad.contains(q.asLong()) && globalBad.getOrDefault(q.asLong(), Integer.MIN_VALUE) < nowTicks, deepY == Integer.MIN_VALUE ? 40 : 160);
        BlockPos best = null;
        double bs = 1e9;
        for (BlockPos m : cands) {
            BlockState s = l.getBlockState(m);
            if (needTool && BlockUtil.breakTicks(p, l, m, s, true, null) >= BlockUtil.INF) continue;
            if (BlockUtil.fluidNear(l, m.getX(), m.getY(), m.getZ(), true)) continue;
            // 물에 잠긴 광석(지하 대수층·물 동굴)은 캐러 가지 않음 — 헤엄쳐 들어갔다가 숨 쉴 곳을 못 찾아 익사하던 문제
            int wet = 0;
            for (Direction d : Direction.values()) if (BlockUtil.isWater(l.getBlockState(m.relative(d)))) wet++;
            // (한 면만 물에 닿아도 건너뜀: 물속에 서서 캐면 5~25배 느려 숨이 찰 때마다 처음부터 다시 캐며 끝없이 오르내림)
            if (wet >= 1) continue;
            // 2칸 안에 물이 여러 칸이면 (물 찬 동굴 옆) 다가가려면 물속을 지나야 함 → 건너뜀 (물속을 오가며 익사·드라운드에게 맞던 문제)
            int water2 = 0;
            for (BlockPos q : BlockPos.betweenClosed(m.offset(-2, -2, -2), m.offset(2, 2, 2)))
                if (BlockUtil.isWater(l.getBlockState(q)) && ++water2 > 3) break;
            if (water2 > 3) continue;
            boolean exposed = false;
            for (Direction d : Direction.values()) if (l.getBlockState(m.relative(d)).isAir()) { exposed = true; break; }
            double dx = m.getX() - c.getX(), dy = m.getY() - c.getY(), dz = m.getZ() - c.getZ();
            double score = Math.sqrt(dx * dx + dz * dz + dy * dy * 3.0) + (exposed ? 0 : 5) + (dy < -2 ? 4 : 0);
            if (deepY != Integer.MIN_VALUE) {
                // 광석 하나당 걸리는 거리로 비교 (한 개짜리보다 조금 멀어도 여러 개 붙은 광맥)
                int n = 0;
                for (BlockPos q : cands) if (Math.abs(q.getX() - m.getX()) <= 3 && Math.abs(q.getY() - m.getY()) <= 3 && Math.abs(q.getZ() - m.getZ()) <= 3) n++;
                double d = Math.sqrt(dx * dx + dz * dz + dy * dy * (dy > 0 ? 3.0 : 1.3)) + (exposed ? 0 : 2);
                score = (d + 2) / Math.min(n, 6);
            }
            if (score < bs) { bs = score; best = m; }
        }
        if (deepY != Integer.MIN_VALUE && bs > 6 && c.getY() > deepY + 10) return null;
        return best;
    }

    public boolean busy() { return target != null; }

    /** 이 근처에 캘 게 있는지 (계획용) */
    public boolean available(Bot bot) {
        return find(bot.p(), bot.level()) != null;
    }
}
