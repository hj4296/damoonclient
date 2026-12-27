package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.damoon.bot.path.PathFinder;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 목표까지 길을 찾고(여러 틱에 나눠서) 따라가기. 실패하면 다시 찾음. */
public final class Nav {
    public enum R { RUNNING, ARRIVED, FAILED }

    private final Bot bot;
    private Goal goal;
    private PathFinder finder;
    private PathExec exec;
    private int fails;
    private int waitTicks;
    public boolean allowBreak = true;
    public boolean allowPlace = true;
    public String info = "";
    private final Set<Long> avoid = new HashSet<>();
    /** 끼었던 이동 → 만료 틱 (길찾기를 새로 해도 3분 동안 기억) */
    private final java.util.Map<Long, Integer> badEdges = new java.util.HashMap<>();

    Nav(Bot bot) { this.bot = bot; }

    public Goal goal() { return goal; }
    public int fails() { return fails; }
    public PathExec exec() { return exec; }

    public void stop() {
        bot.trace += " NAVSTOP";
        goal = null;
        finder = null;
        exec = null;
        fails = 0;
        refind = false;
        avoid.clear();
        Act.stopDig(bot);
    }

    private boolean refind;

    private PathFinder newFinder(LocalPlayer p, BlockPos f, Goal g) {
        PathFinder n = new PathFinder(p.level(), p, f, g, allowPlace ? Inv.count(p, Inv.throwaway()) : 0);
        n.canBreak = allowBreak;
        n.avoid.addAll(avoid);
        badEdges.values().removeIf(t -> t < bot.ticks);
        n.badEdges.addAll(badEdges.keySet());
        return n;
    }

    public final BoatRide boat = new BoatRide();

    /** 가던 길만 버림 (목표는 그대로 → 다음 틱에 지금 자리에서 다시 찾음) */
    public void dropPath() { exec = null; finder = null; refind = false; Act.stopDig(bot); }

    public R go(Goal g) {
        LocalPlayer p = bot.p();
        if (g instanceof Goal.NearXZ n && p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && boat.tick(bot, n.x() + 0.5, n.z() + 0.5)) {
            info = "보트";
            return R.RUNNING;
        }
        if (p.isPassenger()) { bot.ctl.sneak = true; info = "내리는 중"; return R.RUNNING; }
        // '땅 위로' 목표 높이는 서 있는 기둥에 따라 조금씩 달라짐 → 비슷하면 같은 목표로 봄 (매 틱 길을 새로 찾다 제자리에 멈추던 문제)
        // (단, 예전 목표엔 이미 닿았는데 새 목표엔 아직이면 새 목표 — 아니면 '도착'만 반복하며 제자리)
        BlockPos f0 = PathExec.feet(p);
        if (goal instanceof Goal.Above a && g instanceof Goal.Above b && Math.abs(a.y() - b.y()) <= 4
                && !(a.isIn(f0.getX(), f0.getY(), f0.getZ()) && !b.isIn(f0.getX(), f0.getY(), f0.getZ()))) g = goal;
        if (goal == null || !goal.equals(g)) {
            // 움직이는 목표(몹·동물)를 쫓을 때: 멈춰서 새로 찾지 않고, 가던 길을 달리면서 새 길을 계산해 갈아탐
            if (exec != null && goal instanceof Goal.Near a && g instanceof Goal.Near b
                    && Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z()) <= 14) {
                goal = g;
                finder = null;
                refind = true;
            } else {
                stop();
                goal = g;
            }
        }
        BlockPos f = PathExec.feet(p);
        if (g.isIn(f.getX(), f.getY(), f.getZ()) && (p.onGround() || p.isInWater())) {
            exec = null;
            finder = null;
            Act.stopDig(bot);
            info = "도착";
            return R.ARRIVED;
        }
        if (exec != null && refind) {
            if (finder == null && p.onGround()) finder = newFinder(p, f, g);
            if (finder != null) {
                PathFinder.Status fs = finder.step(8_000_000L);
                if (fs != PathFinder.Status.RUNNING) {
                    List<PathFinder.Node> np = finder.path();
                    finder = null;
                    refind = false;
                    if (np != null && np.size() >= 2) { Act.stopDig(bot); exec = new PathExec(np); }
                }
            }
        }
        if (exec != null) {
            PathExec.R r = exec.tick(bot);
            if (r == PathExec.R.RUNNING) {
                info = "이동 " + exec.index() + "/" + (exec.path.size() - 1) + " " + exec.target();
                return R.RUNNING;
            }
            Act.stopDig(bot);
            if (r == PathExec.R.FAILED) {
                fails++;
                bot.log("경로 실패: " + exec.why + " (" + fails + "회)");
                if (exec.why.contains("못 캐는") || exec.why.contains("끼임")) avoid.add(exec.target().pos().asLong());
                if (exec.why.contains("끼임") || exec.why.contains("너무 오래")) {
                    PathFinder.Node a = exec.path.get(Math.min(exec.index(), exec.path.size() - 1)), b = exec.target();
                    badEdges.put(PathFinder.edge(a.x, a.y, a.z, b.x, b.y, b.z), bot.ticks + 20 * 180);
                    // 출발 칸이 살짝 다르게 잡혀도 피하도록 실제 발 위치에서의 이동도 막음
                    BlockPos ff = PathExec.feet(p);
                    badEdges.put(PathFinder.edge(ff.getX(), ff.getY(), ff.getZ(), b.x, b.y, b.z), bot.ticks + 20 * 180);
                }
                waitTicks = 5;
            }
            exec = null;
            if (refind) { refind = false; finder = null; }
            if (fails > 10) return R.FAILED;
        }
        if (waitTicks > 0) { waitTicks--; return R.RUNNING; }
        if (finder == null) {
            if (!(p.onGround() || p.isInWater() || p.onClimbable())) return R.RUNNING;
            finder = newFinder(p, f, g);
        }
        PathFinder.Status s = finder.step(18_000_000L);
        info = "길찾는 중… " + finder.expanded();
        if (s == PathFinder.Status.RUNNING) return R.RUNNING;
        List<PathFinder.Node> path = finder.path();
        finder = null;
        if (path == null || path.size() < 2) {
            fails++;
            bot.log("길 없음 (" + s + ", " + fails + "회)");
            waitTicks = 20;
            return fails > 10 ? R.FAILED : R.RUNNING;
        }
        exec = new PathExec(path);
        return R.RUNNING;
    }
}
