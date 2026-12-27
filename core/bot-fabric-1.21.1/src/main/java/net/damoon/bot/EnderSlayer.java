package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 뒤틀린 숲 엔더맨 직접 사냥: 한 번에 한 마리씩, 도끼 점프 치명타 3방 (돌·철 도끼 9 × 1.5 = 13.5, 체력 40).
 * 엔더맨은 생물이 직접 때리면 순간이동하지 않음 (화살·물에만 피함). 도끼가 차오르는 동안은 방패로 막음.
 * 화나지 않은 엔더맨은 동료를 돕지 않으므로 여러 마리가 모여 있어도 1대1이 됨.
 */
public final class EnderSlayer {
    private int target = -1, since, kills;
    private BlockPos goal;
    private boolean resting;
    private int waited, waitId = -1;
    private double bestR = 99;
    private final Map<Integer, Integer> ignore = new HashMap<>();
    private final Map<Integer, Integer> pick = new HashMap<>();
    public String info = "";

    private static final Predicate<ItemStack> AXE = s -> s.is(Items.DIAMOND_AXE) || s.is(Items.IRON_AXE) || s.is(Items.STONE_AXE) || s.is(Items.NETHERITE_AXE);

    private static void weapon(LocalPlayer p) {
        if (p.getMainHandItem().getItem() instanceof AxeItem) return; // 바꿔 들면 공격 충전이 처음부터라 그대로 둠
        for (var it : new net.minecraft.world.item.Item[]{Items.NETHERITE_AXE, Items.DIAMOND_AXE, Items.IRON_AXE, Items.STONE_AXE})
            if (Inv.select(p, Inv.is(it))) return;
        Inv.selectWeapon(p);
    }

    // ---- 낮은 지붕 (높이 2칸): 키 2.9칸인 엔더맨은 지붕 밑 둘레 8칸에 못 서서 팔이 안 닿고, 나는 칼이 닿음 ----
    private BlockPos roof;
    private boolean built;
    private int buildTicks, roofSince, quiet, stareId = -1, stareTicks, lureFails, lastKillTick, unreach;
    private final Map<Integer, Integer> stared = new HashMap<>();
    private final java.util.Set<Long> badRoof = new java.util.HashSet<>();

    private static boolean solid(ClientLevel l, BlockPos b) { return !l.getBlockState(b).getCollisionShape(l, b).isEmpty(); }

    /** 지붕 자리에 더 놓아야 하는 블록들 (받침 → 지붕 순서) */
    private static java.util.List<BlockPos> blocks(ClientLevel l, BlockPos c) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        // 둘레 바닥이 꺼져 있으면 그 칸은 높이가 3칸이 되어 엔더맨이 들어옴 → 메움
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos q = c.offset(dx, -1, dz);
            if (!solid(l, q) && !solid(l, q.above())) out.add(q);
        }
        boolean anyRoof = false;
        for (int dx = -1; dx <= 1 && !anyRoof; dx++) for (int dz = -1; dz <= 1; dz++) if (solid(l, c.offset(dx, 2, dz))) { anyRoof = true; break; }
        if (!anyRoof) {
            // 받침 기둥 하나 (이미 막힌 모서리가 있으면 그걸 씀)
            BlockPos sup = null;
            int bn = 9;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dz) != 1) continue;
                int n = (solid(l, c.offset(dx, 0, dz)) ? 0 : 1) + (solid(l, c.offset(dx, 1, dz)) ? 0 : 1);
                if (n < bn) { bn = n; sup = c.offset(dx, 0, dz); }
            }
            if (!solid(l, sup)) out.add(sup);
            if (!solid(l, sup.above())) out.add(sup.above());
            out.add(sup.above(2));
            out.add(c.above(2));
        }
        java.util.List<BlockPos> r = new java.util.ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos q = c.offset(dx, 2, dz);
            if (!solid(l, q) && !out.contains(q)) r.add(q);
        }
        r.sort(java.util.Comparator.comparingDouble(q -> q.distSqr(c.above(2))));
        out.addAll(r);
        return out;
    }

    private static boolean canStand(ClientLevel l, BlockPos c) {
        var fl = l.getBlockState(c.below());
        return BlockUtil.floor(l, c.getX(), c.getY() - 1, c.getZ(), fl) && !BlockUtil.hurts(fl) && fl.getFluidState().isEmpty()
                && !solid(l, c) && !solid(l, c.above()) && l.getBlockState(c).getFluidState().isEmpty() && !solid(l, c.above(2));
    }

    /** 엔더맨(키 3칸, 한 칸 오르기·3칸 내려가기)이 자리 옆에서 9칸 안으로 걸어 다닐 수 있는 칸 수 */
    private static int open(ClientLevel l, BlockPos c) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos s = step(l, c.relative(d, 2));
            if (s != null && seen.add(BlockPos.asLong(s.getX(), 0, s.getZ()))) q.add(s);
        }
        int n = 0;
        while (!q.isEmpty() && n < 160) {
            BlockPos b = q.poll();
            n++;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos t = b.relative(d);
                if (Math.abs(t.getX() - c.getX()) > 9 || Math.abs(t.getZ() - c.getZ()) > 9 || Math.abs(t.getX() - c.getX()) < 2 && Math.abs(t.getZ() - c.getZ()) < 2) continue;
                if (seen.contains(BlockPos.asLong(t.getX(), 0, t.getZ()))) continue;
                BlockPos s = step(l, t);
                if (s == null) continue;
                seen.add(BlockPos.asLong(t.getX(), 0, t.getZ()));
                q.add(s);
            }
        }
        return n;
    }

    /** 자리 c 옆까지 엔더맨이 걸어올 수 있는 칸들 (거꾸로 퍼져 나감: 한 칸 오르기, 3칸 내려오기) */
    private static java.util.Set<Long> reachable(ClientLevel l, BlockPos c) { return reachable(l, c, null); }

    private static java.util.Set<Long> reachable(ClientLevel l, BlockPos c, BlockPos seed) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
        if (seed != null) { seen.add(seed.asLong()); q.add(seed); }
        else for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos s = step(l, c.relative(d, 2));
            if (s != null && seen.add(s.asLong())) q.add(s);
        }
        while (!q.isEmpty() && seen.size() < 3500) {
            BlockPos b = q.poll();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 3; dy++) {
                BlockPos t = b.relative(d).above(dy);
                if (Math.abs(t.getX() - c.getX()) > 34 || Math.abs(t.getZ() - c.getZ()) > 34 || seen.contains(t.asLong())) continue;
                if (!solid(l, t.below()) || solid(l, t) || solid(l, t.above()) || solid(l, t.above(2)) || !l.getBlockState(t).getFluidState().isEmpty()) continue;
                if (dy > 0 && solid(l, b.above(dy + 2))) continue;
                seen.add(t.asLong());
                q.add(t);
            }
        }
        return seen;
    }

    private static boolean canCome(java.util.Set<Long> reach, Entity e) {
        if (reach == null) return true;
        BlockPos b = e.blockPosition();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++) if (reach.contains(b.offset(dx, dy, dz).asLong())) return true;
        return false;
    }

    private static BlockPos step(ClientLevel l, BlockPos t) {
        for (int dy = 1; dy >= -1; dy--) {
            BlockPos s = t.above(dy);
            if (solid(l, s.below()) && !solid(l, s) && !solid(l, s.above()) && !solid(l, s.above(2)) && l.getBlockState(s).getFluidState().isEmpty()) return s;
        }
        return null;
    }

    /** 앉아서 엔더맨이 가장 많이 보이는 (그리고 가깝고 블록이 적게 드는) 자리 */
    private BlockPos findRoof(Bot bot, ClientLevel l, LocalPlayer p, BlockPos f) {
        java.util.List<Vec3> eyes = new java.util.ArrayList<>();
        for (Entity e : l.entitiesForRendering())
            if (e instanceof EnderMan em && em.isAlive() && em.distanceTo(p) < 64) eyes.add(em.getEyePosition());
        BlockPos best = null;
        double bs = 0.3, bs2 = -1e9;
        java.util.List<Object[]> top = new java.util.ArrayList<>();
        int have = Inv.count(p, Inv.throwaway());
        for (int dx = -22; dx <= 22; dx += 2) for (int dz = -22; dz <= 22; dz += 2) for (int dy = 9; dy >= -9; dy--) {
            BlockPos c = f.offset(dx, dy, dz);
            if (!canStand(l, c) || badRoof.contains(c.asLong() >> 2)) continue;
            Vec3 eye = new Vec3(c.getX() + 0.5, c.getY() + 1.62, c.getZ() + 0.5);
            double score = -Math.sqrt(c.distSqr(f)) * 0.07 - Math.abs(dy) * 0.08;
            for (Vec3 v : eyes) {
                double d = v.distanceTo(eye);
                if (d > 40 || Math.abs(v.y - eye.y) > d * 0.5) continue; // 가파른 위아래는 지붕·바닥에 가림
                if (l.clip(new net.minecraft.world.level.ClipContext(eye, v, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS)
                    score += d < 24 ? 1.2 : 0.8;
            }
            if (score <= bs) continue;
            int need = blocks(l, c).size();
            if (need > have - 2 || need > 18) continue;
            score -= need * 0.04;
            if (score <= bs) continue;
            // 엔더맨이 걸어올 수 있는 땅이 넓어야 함 (울퉁불퉁한 곳에선 화난 놈이 앞까지 못 오고 멀뚱히 서 있음)
            int open = open(l, c);
            if (open < 45) continue;
            score -= (1 - Math.min(1, open / 140.0)) * 3;
            top.add(new Object[]{score, c});
            if (top.size() > 200) break;
        }
        // 점수 높은 후보 몇 곳만 자세히: 실제로 걸어올 수 있는 엔더맨 수
        top.sort((a, b) -> Double.compare((double) b[0], (double) a[0]));
        java.util.List<EnderMan> all = new java.util.ArrayList<>();
        for (Entity e : l.entitiesForRendering()) if (e instanceof EnderMan em && em.isAlive() && em.distanceTo(p) < 60) all.add(em);
        int tried = 0;
        java.util.List<BlockPos> done = new java.util.ArrayList<>();
        for (Object[] o : top) {
            BlockPos c = (BlockPos) o[1];
            boolean dup = false;
            for (BlockPos q : done) if (q.distSqr(c) < 16) { dup = true; break; }
            if (dup) continue;
            done.add(c);
            if (++tried > 6) break;
            java.util.Set<Long> rs = reachable(l, c);
            Vec3 eye = new Vec3(c.getX() + 0.5, c.getY() + 1.62, c.getZ() + 0.5);
            // 걸어 다닐 땅이 넓을수록 순간이동해 온 놈도 앞까지 옴
            double sc = -Math.sqrt(c.distSqr(f)) * 0.06 + Math.min(rs.size(), 1200) / 600.0;
            int n = 0;
            for (EnderMan em : all) {
                double d = em.getEyePosition().distanceTo(eye);
                // 16칸보다 먼 화난 엔더맨은 1.5초마다 내 쪽으로 순간이동해 옴 → 길이 없어도 됨. 가까운데 길이 없으면 못 옴
                if (d > 40) continue;
                boolean walk = canCome(rs, em);
                if (!walk && d < 18) { sc -= 0.3; continue; }
                boolean see = l.clip(new net.minecraft.world.level.ClipContext(eye, em.getEyePosition(), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
                if (!see) continue;
                n++;
                sc += walk ? 1.2 : 0.7;
            }
            if (n == 0) continue;
            if (best == null || sc > bs2) { bs2 = sc; best = c; reach = rs; }
        }
        return best;
    }

    /** 할 일이 있으면 true, 근처에 잡을 엔더맨이 없으면 false (숲의 다른 곳으로) */
    /** 이미 지붕 자리를 잡았거나 싸우는 중 */
    private BlockPos lastRoof;
    /** 지붕 없이 평온한 엔더맨을 하나씩 기습 (셋 이상 화나면 지붕으로) */
    public static boolean duelOnly = true;
    private java.util.Set<Long> reach;

    public boolean busy() { return roof != null || herd != null || den != null || target >= 0; }

    public boolean tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        BlockPos f = net.damoon.bot.path.PathExec.feet(p);
        int angry = 0, calm = 0;
        EnderMan close = null, hit = null;
        double cd = 1e9, rd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof EnderMan em) || !em.isAlive()) continue;
            double d = em.distanceTo(p);
            if (!em.isCreepy()) { if (d < 50) calm++; continue; }
            if (d < 24) angry++;
            if (d < cd) { cd = d; close = em; }
            double r = Act.reach(p, em.getBoundingBox());
            if (r < rd) { rd = r; hit = em; }
        }
        Entity t = target >= 0 ? l.getEntity(target) : null;
        if (target >= 0 && t != null && !t.isAlive()) {
            kills++; lastKillTick = bot.ticks; target = -1;
            bot.log("엔더맨 처치 " + kills + " (진주 " + Inv.count(p, Items.ENDER_PEARL) + ")");
        }
        // 방패가 있으면 받아치기가 가장 빠르고 안 맞음. 방패가 없으면 지붕/굴
        if (duelOnly && (p.getOffhandItem().is(Items.SHIELD) || cd < 5 && !built)) { roof = null; den = null; herd = null; return duel(bot); }
        if (den != null) return denTick(bot, l, p, f, angry, close, cd, hit, rd);
        if (roof == null) {
            if (angry + calm == 0) return false;
            // 자리로 가기 전에 화난 놈이 붙으면 도끼 치명타로 맞섬
            if (close != null && cd < 5 && p.getHealth() > 8) return duel(bot);
            if (findDen(bot, l, p, f)) {
                denSince = lastKillTick = bot.ticks; quiet = 0; built = false; herd = null;
                bot.dbg("언덕 굴 자리 " + den.toShortString() + " 입구 " + denDir + " 내 위치 " + f.toShortString() + " 평온 " + calm);
                return denTick(bot, l, p, f, angry, close, cd, hit, rd);
            }
            roof = findRoof(bot, l, p, f);
            if (roof == null) {
                if (angry > 0 && cd < 10) return duel(bot);
                return approach(bot, l, p);
            }
            built = false; buildTicks = 0; roofSince = bot.ticks; quiet = 0; lastKillTick = bot.ticks;
            bot.dbg("지붕 자리 " + roof.toShortString() + " 내 위치 " + f.toShortString() + " 블록 " + blocks(l, roof).size() + " 평온 " + calm);
        }
        bot.reflex.ignoreEndermenUntil = bot.ticks + 5;
        boolean inside = f.equals(roof);
        // 진주: 닿을 수 있는 화난 놈이 없을 때 나가서 주움
        if (built && (close == null || cd > 9)) {
            ItemEntity drop = null;
            for (Entity e : l.entitiesForRendering())
                if (e instanceof ItemEntity ie && ie.getItem().is(Items.ENDER_PEARL) && ie.distanceTo(p) < 16 && pick.getOrDefault(ie.getId(), 0) < 20 * 8
                        && (drop == null || ie.distanceTo(p) < drop.distanceTo(p))) drop = ie;
            if (drop != null) {
                pick.merge(drop.getId(), 1, Integer::sum);
                info = "엔더 진주 줍는 중";
                if (drop.distanceTo(p) < 2.2) { bot.nav.stop(); bot.ctl.lookYaw(p, drop.position(), 20f); bot.ctl.fwd = true; }
                else if (bot.nav.go(new Goal.Near(drop.blockPosition(), 1.0)) == Nav.R.FAILED) { bot.nav.stop(); pick.put(drop.getId(), 9999); }
                return true;
            }
        }
        // 새 지붕을 짓기 전에 화난 놈이 붙으면 마지막 지붕으로 되돌아감
        if (!built && lastRoof != null && close != null && cd < 12 && !roof.equals(lastRoof) && lastRoof.distSqr(f) < 14 * 14 && blocks(l, lastRoof).size() <= 2) {
            roof = lastRoof; built = true; quiet = 0; lastKillTick = bot.ticks; inside = f.equals(roof);
            bot.log("화난 엔더맨 → 지붕 밑으로 되돌아감");
        }
        if (!inside) {
            info = "낮은 지붕 자리로 (" + (int) Math.sqrt(roof.distSqr(f)) + "칸)";
            if (f.distSqr(roof) <= 2 && f.getY() == roof.getY()) {
                bot.nav.stop();
                bot.pathDriving = true;
                bot.ctl.lookYaw(p, Vec3.atBottomCenterOf(roof), 20f);
                bot.ctl.fwd = true;
                return true;
            }
            Nav.R nr = bot.nav.go(new Goal.Block(roof.getX(), roof.getY(), roof.getZ(), false));
            if (nr == Nav.R.FAILED || bot.ticks - roofSince > 20 * 30 && !built) { bot.nav.stop(); badRoof.add(roof.asLong() >> 2); roof = null; }
            return true;
        }
        bot.nav.stop();
        // 가운데에 섬
        double ox = roof.getX() + 0.5 - p.getX(), oz = roof.getZ() + 0.5 - p.getZ();
        if (ox * ox + oz * oz > 0.04 && (built || buildTicks % 3 == 0)) { bot.ctl.sneak = true; bot.ctl.moveToward(p, Vec3.atBottomCenterOf(roof)); }
        if (!built) {
            info = "낮은 지붕 짓는 중 (엔더맨이 못 들어오는 높이 2칸)";
            if (++buildTicks > 20 * 12) { badRoof.add(roof.asLong() >> 2); roof = null; return true; }
            java.util.List<BlockPos> bl = blocks(l, roof);
            for (BlockPos w : bl) {
                int r = Placer.placeAt(bot, w, Inv.throwaway());
                if (r == -1) continue;
                return true;
            }
            if (!bl.isEmpty()) return true;
            built = true;
            lastRoof = roof;
            lastKillTick = bot.ticks;
            bot.log("낮은 지붕 완성 (" + (bot.ticks - roofSince) / 20 + "초) → 엔더맨 부르기");
        }
        float hp = p.getHealth();
        if (hp < 15 && (hit == null || rd > 4)) bot.reflex.forceEat = true;
        info = "낮은 지붕 밑 사냥 (잡은 수 " + kills + ", 화난 놈 " + angry + ")";
        if (hit != null && rd <= 3.0) {
            quiet = 0; unreach = 0;
            target = hit.getId();
            Inv.selectWeapon(p);
            bot.ctl.use = false;
            bot.ctl.speed = 60f;
            bot.ctl.lookAt(p, hit.position().add(0, 0.4, 0)); // 눈이 아니라 다리 (눈을 보면 순간이동)
            if (Act.attack(bot, hit, 0.95f)) bot.dbg(String.format("지붕 공격: 체력 %.0f 거리 %.2f 내 체력 %.0f", hit.getHealth(), rd, hp));
            return true;
        }
        // 다음 엔더맨 쳐다보기 (여러 마리를 불러도 안전)
        if (angry < 4) {
            EnderMan s = stareId >= 0 && l.getEntity(stareId) instanceof EnderMan e0 && e0.isAlive() && !e0.isCreepy() ? e0 : null;
            if (s == null || ++stareTicks > 30 || !p.hasLineOfSight(s)) {
                if (s != null) stared.put(s.getId(), bot.ticks + 20 * 5);
                s = null; stareTicks = 0;
                double bd = 48;
                for (Entity e : l.entitiesForRendering())
                    if (e instanceof EnderMan em && em.isAlive() && !em.isCreepy() && (em.distanceTo(p) > 18 || canCome(reach, em)) && bot.ticks >= stared.getOrDefault(em.getId(), 0) && em.distanceTo(p) < bd && p.hasLineOfSight(em)) { bd = em.distanceTo(p); s = em; }
                stareId = s == null ? -1 : s.getId();
            }
            if (s != null) {
                quiet = 0;
                info = "엔더맨 눈을 쳐다봐서 부르는 중 (" + (int) s.distanceTo(p) + "칸, 화난 놈 " + angry + ")";
                bot.ctl.allowEnderGaze = true;
                bot.ctl.speed = 60f;
                bot.ctl.use = false;
                bot.ctl.lookAt(p, s.getEyePosition());
                return true;
            }
        }
        // 화난 놈이 못 오고 서 있으면 8초, 아무도 없으면 4초 뒤 자리를 옮김
        if (close != null && cd < 24) bot.ctl.look(p.getYRot(), 60f);
        // 화난 놈을 둔 채 지붕을 나가면 여럿에게 맞아 죽음 → 화가 풀릴 때(20~40초)까지는 안에서 기다림
        if (++quiet > (angry > 1 ? 20 * 30 : angry > 0 ? 20 * 10 : 20 * 4) || bot.ticks - lastKillTick > 20 * 60 && angry == 0) {
            bot.log("이 자리엔 더 안 옴 → 옮김 (잡은 수 " + kills + ")");
            badRoof.add(roof.asLong() >> 2);
            roof = null;
        }
        return true;
    }

    // ---------------- 언덕 굴: 벽에 높이 2칸·깊이 2칸 굴 (엔더맨은 못 들어오고 못 때리지만 내 칼은 닿음) ----------------
    /** 굴 안쪽 칸 (싸우는 자리) */
    private BlockPos den;
    /** 굴 입구가 향하는 쪽 */
    private net.minecraft.core.Direction denDir;
    private int denSince;
    private final java.util.Set<Long> badDen = new java.util.HashSet<>();

    /** 굴을 팔 언덕 찾기: 입구 앞이 넓고 엔더맨이 많이 보이는 벽 */
    private boolean findDen(Bot bot, ClientLevel l, LocalPlayer p, BlockPos f) {
        java.util.List<EnderMan> all = new java.util.ArrayList<>();
        for (Entity e : l.entitiesForRendering()) if (e instanceof EnderMan em && em.isAlive() && em.distanceTo(p) < 60) all.add(em);
        if (all.isEmpty()) return false;
        int have = Inv.count(p, Inv.throwaway());
        java.util.List<Object[]> top = new java.util.ArrayList<>();
        for (int dx = -20; dx <= 20; dx++) for (int dz = -20; dz <= 20; dz++) for (int dy = -8; dy <= 8; dy++) {
            BlockPos m = f.offset(dx, dy, dz);
            if (!solid(l, m.below()) || solid(l, m) || solid(l, m.above()) || solid(l, m.above(2)) || !l.getBlockState(m).getFluidState().isEmpty()) continue;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                net.minecraft.core.Direction in = d.getOpposite();
                BlockPos a = m.relative(in), c = a.relative(in);
                if (badDen.contains(c.asLong())) continue;
                // 바닥과 천장은 원래 있어야 함
                if (!solid(l, a.below()) || !solid(l, c.below()) || !solid(l, a.above(2)) || !solid(l, c.above(2))) continue;
                int dig = 0, put = 0;
                boolean ok = true;
                for (BlockPos q : new BlockPos[]{a, a.above(), c, c.above()}) {
                    var st = l.getBlockState(q);
                    if (!st.getFluidState().isEmpty() || BlockUtil.fluidNear(l, q.getX(), q.getY(), q.getZ(), true)) { ok = false; break; }
                    if (solid(l, q)) { if (!BlockUtil.breakable(l, q.getX(), q.getY(), q.getZ(), st)) { ok = false; break; } dig++; }
                }
                if (!ok) continue;
                for (BlockPos q : denWalls(c, d)) if (!solid(l, q)) put++;
                if (put > 3 || put > have) continue;
                Vec3 eye = new Vec3(m.getX() + 0.5, m.getY() + 1.62, m.getZ() + 0.5);
                double sc = -Math.sqrt(m.distSqr(f)) * 0.09 - Math.abs(dy) * 0.08 - dig * 0.1 - put * 0.2;
                int n = 0;
                for (EnderMan em : all) {
                    Vec3 v = em.getEyePosition().subtract(eye);
                    double r = v.length(), fw = v.x * d.getStepX() + v.z * d.getStepZ(), sd = Math.abs(v.x * d.getStepZ()) + Math.abs(v.z * d.getStepX());
                    if (r > 40 || fw < 2 || sd > fw || Math.abs(v.y) > fw * 0.45) continue;
                    n++;
                    sc += r < 20 ? 1.2 : 0.7;
                }
                if (n > 0) top.add(new Object[]{sc, m, d, c});
            }
        }
        top.sort((x, y) -> Double.compare((double) y[0], (double) x[0]));
        double bs = 0.5;
        den = null;
        int tried = 0;
        java.util.List<BlockPos> done = new java.util.ArrayList<>();
        for (Object[] o : top) {
            BlockPos m = (BlockPos) o[1];
            boolean dup = false;
            for (BlockPos q : done) if (q.distSqr(m) < 9) { dup = true; break; }
            if (dup) continue;
            done.add(m);
            if (++tried > 8) break;
            net.minecraft.core.Direction d = (net.minecraft.core.Direction) o[2];
            java.util.Set<Long> rs = reachable(l, m, m);
            Vec3 eye = new Vec3(m.getX() + 0.5, m.getY() + 1.62, m.getZ() + 0.5);
            double sc = -Math.sqrt(m.distSqr(f)) * 0.09 + Math.min(rs.size(), 1200) / 600.0;
            int n = 0;
            for (EnderMan em : all) {
                Vec3 v = em.getEyePosition().subtract(eye);
                double r = v.length(), fw = v.x * d.getStepX() + v.z * d.getStepZ(), sd = Math.abs(v.x * d.getStepZ()) + Math.abs(v.z * d.getStepX());
                if (r > 40 || fw < 2 || sd > fw || Math.abs(v.y) > fw * 0.45) continue;
                boolean walk = canCome(rs, em);
                if (!walk && r < 18) continue;
                if (l.clip(new net.minecraft.world.level.ClipContext(eye, em.getEyePosition(), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
                n++;
                sc += walk ? 1.2 : 0.7;
            }
            if (n > 0 && sc > bs) { bs = sc; den = (BlockPos) o[3]; denDir = d; reach = rs; }
        }
        return den != null;
    }

    /** 굴 옆벽과 뒷벽 */
    private static java.util.List<BlockPos> denWalls(BlockPos c, net.minecraft.core.Direction d) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        BlockPos a = c.relative(d);
        for (int y = 0; y <= 1; y++) {
            out.add(c.relative(d.getOpposite()).above(y));
            for (net.minecraft.core.Direction s : new net.minecraft.core.Direction[]{d.getClockWise(), d.getCounterClockWise()}) { out.add(c.relative(s).above(y)); out.add(a.relative(s).above(y)); }
        }
        return out;
    }

    private void leaveDen(Bot bot, String why) {
        bot.log(why + " → 다른 곳으로 (잡은 수 " + kills + ")");
        badDen.add(den.asLong());
        den = null;
        bot.nav.stop();
    }

    private boolean denTick(Bot bot, ClientLevel l, LocalPlayer p, BlockPos f, int angry, EnderMan close, double cd, EnderMan hit, double rd) {
        bot.reflex.ignoreEndermenUntil = bot.ticks + 5;
        BlockPos a = den.relative(denDir), m = a.relative(denDir);
        boolean in = f.equals(den) || f.equals(a);
        float hp = p.getHealth();
        // 진주 줍기 (가까이에 화난 놈이 없을 때)
        if (built && (close == null || cd > 9)) {
            ItemEntity drop = null;
            for (Entity e : l.entitiesForRendering())
                if (e instanceof ItemEntity ie && ie.getItem().is(Items.ENDER_PEARL) && ie.distanceTo(p) < 16 && pick.getOrDefault(ie.getId(), 0) < 20 * 8
                        && (drop == null || ie.distanceTo(p) < drop.distanceTo(p))) drop = ie;
            if (drop != null) {
                pick.merge(drop.getId(), 1, Integer::sum);
                info = "엔더 진주 줍는 중";
                if (drop.distanceTo(p) < 2.2) { bot.nav.stop(); bot.ctl.lookYaw(p, drop.position(), 20f); bot.ctl.fwd = true; }
                else if (bot.nav.go(new Goal.Near(drop.blockPosition(), 1.0)) == Nav.R.FAILED) { bot.nav.stop(); pick.put(drop.getId(), 9999); }
                return true;
            }
        }
        if (!built) {
            info = "언덕에 굴 파는 중 (엔더맨이 못 들어오는 높이 2칸)";
            if (bot.ticks - denSince > 20 * 25) { leaveDen(bot, "굴을 제때 못 팜"); return true; }
            if (!in && !f.equals(m)) {
                if (bot.nav.go(new Goal.Block(m.getX(), m.getY(), m.getZ(), false)) == Nav.R.FAILED) leaveDen(bot, "굴 자리로 길이 없음");
                return true;
            }
            bot.nav.stop();
            for (BlockPos q : new BlockPos[]{a.above(), a, den.above(), den}) if (solid(l, q)) { bot.ctl.speed = 90f; Act.dig(bot, q); return true; }
            Act.stopDig(bot);
            if (!f.equals(den)) { bot.pathDriving = true; bot.ctl.speed = 90f; bot.ctl.lookYaw(p, Vec3.atBottomCenterOf(den), 10f); bot.ctl.fwd = true; return true; }
            for (BlockPos w : denWalls(den, denDir)) {
                if (solid(l, w)) continue;
                if (Placer.placeAt(bot, w, Inv.throwaway()) != -1) return true;
            }
            built = true;
            quiet = 0;
            lastKillTick = bot.ticks;
            bot.log("언덕 굴 완성 (" + (bot.ticks - denSince) / 20 + "초) → 엔더맨 부르기");
        }
        // 화난 놈이 가까우면 안쪽, 아니면 입구 쪽에서 넓게 보며 부름
        boolean back = close != null && cd < 7 || hp < 12;
        BlockPos st = back ? den : a;
        if (!in) {
            info = "굴로 돌아가는 중";
            if (f.equals(m)) { bot.nav.stop(); bot.pathDriving = true; bot.ctl.speed = 90f; bot.ctl.lookYaw(p, Vec3.atBottomCenterOf(den), 10f); bot.ctl.fwd = true; }
            else if (bot.nav.go(new Goal.Block(a.getX(), a.getY(), a.getZ(), false)) == Nav.R.FAILED) leaveDen(bot, "굴로 못 돌아감");
            return true;
        }
        bot.nav.stop();
        // 안쪽 칸의 뒤로 조금 붙어 섬 (입구의 엔더맨 팔이 안 닿고 내 칼은 닿는 거리)
        Vec3 at = Vec3.atBottomCenterOf(st).add(back ? -denDir.getStepX() * 0.05 : 0, 0, back ? -denDir.getStepZ() * 0.05 : 0);
        if (Math.hypot(at.x - p.getX(), at.z - p.getZ()) > 0.16) bot.ctl.moveToward(p, at);
        if (hp < 15 && (hit == null || rd > 4)) bot.reflex.forceEat = true;
        info = "언덕 굴 사냥 (잡은 수 " + kills + ", 화난 놈 " + angry + ")";
        if (hit != null && rd <= 3.0 && p.hasLineOfSight(hit)) {
            quiet = 0;
            target = hit.getId();
            Inv.selectWeapon(p);
            bot.ctl.use = false;
            bot.ctl.speed = 60f;
            bot.ctl.lookAt(p, hit.position().add(0, 0.6, 0));
            if (Act.attack(bot, hit, 0.95f)) bot.dbg(String.format("굴 공격: 체력 %.0f 거리 %.2f 내 체력 %.0f", hit.getHealth(), rd, hp));
            return true;
        }
        if (angry < 4 && hp >= 12) {
            EnderMan s = stareId >= 0 && l.getEntity(stareId) instanceof EnderMan e0 && e0.isAlive() && !e0.isCreepy() ? e0 : null;
            if (s == null || ++stareTicks > 30 || !p.hasLineOfSight(s)) {
                if (s != null) stared.put(s.getId(), bot.ticks + 20 * 5);
                s = null; stareTicks = 0;
                double bd = 48;
                for (Entity e : l.entitiesForRendering())
                    if (e instanceof EnderMan em && em.isAlive() && !em.isCreepy() && (em.distanceTo(p) > 18 || canCome(reach, em)) && bot.ticks >= stared.getOrDefault(em.getId(), 0)
                            && em.distanceTo(p) < bd && p.hasLineOfSight(em)) { bd = em.distanceTo(p); s = em; }
                stareId = s == null ? -1 : s.getId();
            }
            if (s != null) {
                quiet = 0;
                info = "굴에서 엔더맨 부르는 중 (" + (int) s.distanceTo(p) + "칸, 화난 놈 " + angry + ")";
                bot.ctl.allowEnderGaze = true;
                bot.ctl.speed = 60f;
                bot.ctl.use = false;
                bot.ctl.lookAt(p, s.getEyePosition());
                return true;
            }
        }
        // 화난 놈을 쳐다보면 굳으므로 땅을 보며 기다림
        bot.ctl.look(denDir.toYRot(), 60f);
        if (++quiet > (angry > 1 ? 20 * 25 : angry > 0 ? 20 * 10 : 20 * 3)) leaveDen(bot, "굴 앞이 조용함");
        return true;
    }

    private BlockPos herd;
    private int herdSince;
    private final java.util.Set<Long> herdBad = new java.util.HashSet<>();

    /** 여기선 마땅한 자리가 없으면 엔더맨이 가장 많이 모인 곳으로 (같은 층까지) 감 */
    private boolean approach(Bot bot, ClientLevel l, LocalPlayer p) {
        if (herd == null || bot.ticks - herdSince > 20 * 25) {
            if (herd != null) herdBad.add(herd.asLong() >> 4);
            herd = null;
            double bs = -1e9;
            java.util.List<EnderMan> all = new java.util.ArrayList<>();
            for (Entity e : l.entitiesForRendering()) if (e instanceof EnderMan em && em.isAlive() && !em.isInWater()) all.add(em);
            for (EnderMan em : all) {
                double d = Math.hypot(em.getX() - p.getX(), em.getZ() - p.getZ()) + Math.abs(em.getY() - p.getY()) * 1.5;
                if (d < 9 || herdBad.contains(em.blockPosition().asLong() >> 4)) continue;
                int n = 0;
                for (EnderMan o : all) if (o.distanceTo(em) < 18 && Math.abs(o.getY() - em.getY()) < 6) n++;
                double sc = Math.min(n, 6) * 8 - d * 0.6 + Math.min(open(l, em.blockPosition()), 140) * 0.1;
                if (sc > bs) { bs = sc; herd = em.blockPosition(); }
            }
            herdSince = bot.ticks;
            if (herd == null) return false;
            bot.dbg("엔더맨 무리로 " + herd.toShortString());
        }
        info = "엔더맨이 모인 곳으로 (" + (int) Math.sqrt(p.blockPosition().distSqr(herd)) + "칸)";
        bot.reflex.ignoreEndermenUntil = bot.ticks + 5;
        Nav.R r = bot.nav.go(new Goal.Near(herd, 7));
        if (r != Nav.R.RUNNING) {
            bot.nav.stop();
            if (r == Nav.R.FAILED) herdBad.add(herd.asLong() >> 4);
            badRoof.clear();
            herd = null;
            return r != Nav.R.FAILED;
        }
        return true;
    }

    /** 지붕 없이 맞붙기: 도끼 점프 치명타 (한 방 13.5) */
    private boolean duel(Bot bot) {
        last = info;
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        bot.reflex.ignoreEndermenUntil = bot.ticks + 5; // 엔더맨은 여기서 직접 상대
        EnderMan near = null;
        double nd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof EnderMan em) || !em.isAlive() || !em.isCreepy()) continue;
            double d = em.distanceTo(p);
            if (d < 8 && d < nd && bot.ticks >= ignore.getOrDefault(em.getId(), 0)) { nd = d; near = em; }
        }
        float hp = p.getHealth();
        if (near != null) bot.reflex.noEatUntil = bot.ticks + 3;
        // 화난 놈이 코앞인데 길을 걷거나 다른 놈을 쫓지 않음 → 그놈부터 방패로 상대
        if (near != null && nd < 4.5 && p.getOffhandItem().is(Items.SHIELD) && target != near.getId()) set(bot, near);
        if (hp < 10) resting = true;
        if (hp >= 15) resting = false;
        if (resting && near == null) {
            bot.reflex.forceEat = true;
            bot.nav.stop();
            info = "먹으며 회복 중";
            return true;
        }
        if (near == null) for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof ItemEntity ie) || !ie.getItem().is(Items.ENDER_PEARL) || ie.distanceTo(p) > 14) continue;
            if (pick.merge(ie.getId(), 1, Integer::sum) > 20 * 8) continue;
            info = "엔더 진주 줍는 중";
            if (ie.distanceTo(p) < 2.5 && Math.abs(ie.getY() - p.getY()) < 1.2) { bot.nav.stop(); bot.ctl.lookYaw(p, ie.position(), 20f); bot.ctl.fwd = true; return true; }
            if (bot.nav.go(new Goal.Near(ie.blockPosition(), 1.0)) != Nav.R.FAILED) return true;
            bot.nav.stop();
        }
        // 방금 엔더맨에게 맞았으면 (다음 타격은 20틱 뒤) 무엇을 하던 중이든 때린 놈을 보고 방패부터
        if (p.getOffhandItem().is(Items.SHIELD) && bot.lastAttacker instanceof EnderMan hit && hit.isAlive() && hit.isCreepy() && bot.ticks - bot.lastAttackTick < 24
                && hit.distanceTo(p) < 4.5 && target != hit.getId() && !p.isBlocking()) set(bot, hit);
        Entity t = target >= 0 ? l.getEntity(target) : null;
        if (target >= 0 && t != null && !t.isAlive()) { kills++; bot.log("엔더맨 처치 " + kills + " (진주 " + Inv.count(p, Items.ENDER_PEARL) + ")"); t = null; target = -1; }
        if (near != null && (t == null || t != near && (t.distanceTo(p) > 6 || t instanceof EnderMan x && !x.isCreepy() && nd < 5))) { t = near; set(bot, t); }
        if (t != null && bot.ticks - since > 20 * 10 && t.distanceTo(p) > 5) { ignore.put(target, bot.ticks + 20 * 30); t = null; }
        if (t == null) {
            double bd = 60;
            for (Entity e : l.entitiesForRendering()) {
                if (!(e instanceof EnderMan em) || !em.isAlive() || bot.ticks < ignore.getOrDefault(em.getId(), 0)) continue;
                // 높이 차이가 크거나 안 보이는 놈은 가는 데 오래 걸림
                double d = em.distanceTo(p) + Math.abs(em.getY() - p.getY()) * 2 + (p.hasLineOfSight(em) ? 0 : 10);
                if (d < bd) { bd = d; t = em; }
            }
            if (t == null) { target = -1; return false; }
            set(bot, t);
        }
        EnderMan em = (EnderMan) t;
        double r = Act.reach(p, em.getBoundingBox());
        weapon(p);
        float ch = p.getAttackStrengthScale(0.5f);
        boolean shield = p.getOffhandItem().is(Items.SHIELD);
        info = "엔더맨 사냥 — 도끼 치명타 (" + (int) Math.ceil(em.getHealth()) + "/40, 잡은 수 " + kills + ")";
        boolean los = p.hasLineOfSight(em);
        // 화난 놈이 코앞이면 가려져 있어도 방패를 들고 그쪽을 봄 (모서리 너머로 맞던 문제)
        if (em.isCreepy() && shield && em.distanceTo(p) < 4 && !los && ++blind < 60) { bot.nav.stop(); bot.ctl.lookAt(p, em.position().add(0, 1.0, 0)); bot.ctl.use = true; return true; }
        if (los) blind = 0;
        if (r > 3.8 || !los) {
            if (r < bestR - 0.4 || em.getId() != waitId) { bestR = r; waited = 0; waitId = em.getId(); }
            if (em.isCreepy() && (los && r < 8 && ++waited < 30 || em.distanceTo(p) < 4 && ++waited < 60)) {
                // 화난 놈은 스스로 옴: 방패 들고 기다림
                bot.nav.stop();
                bot.ctl.lookAt(p, em.position().add(0, 1.0, 0));
                bot.ctl.use = shield;
                return true;
            }
            BlockPos at = em.blockPosition();
            if (goal == null || goal.distSqr(at) > 5) goal = at;
            Nav.R nr = bot.nav.go(new Goal.Near(goal, 1.8));
            if (nr == Nav.R.FAILED) { bot.nav.stop(); ignore.put(target, bot.ticks + 20 * 20); target = -1; }
            if (nr == Nav.R.ARRIVED) {
                goal = null;
                // 기둥 모서리에 가려 서로 못 때리는 자리 → 직접 돌아 들어가 보고, 그래도 안 되면 다른 놈
                bot.nav.stop();
                bot.ctl.lookYaw(p, em.position(), 20f);
                bot.ctl.fwd = true;
                if (bot.ticks / 12 % 2 == 0) bot.ctl.left = true; else bot.ctl.right = true;
                if (p.horizontalCollision && p.onGround()) bot.ctl.jump = true;
                if (++corner > 40) { corner = 0; ignore.put(target, bot.ticks + 20 * 8); target = -1; }
            }
            return true;
        }
        waited = 0; bestR = 99; corner = 0;
        bot.nav.stop();
        bot.ctl.speed = 60f;
        if (em.isCreepy() && shield) return counter(bot, l, p, em, r, ch);
        // 4칸 안에서 눈을 마주치면 순간이동해 버리므로 가슴 아래를 봄
        bot.ctl.lookAt(p, em.position().add(0, 1.0, 0));
        boolean roof = !l.getBlockState(p.blockPosition().above(2)).getCollisionShape(l, p.blockPosition().above(2)).isEmpty();
        // 첫 방(아직 안 화남)은 다 찰 때까지 기다렸다가, 그 뒤엔 차오르는 동안 방패
        boolean ready = ch >= (roof ? 0.95f : 0.66f);
        if (!ready && p.onGround()) {
            bot.ctl.use = shield && em.isCreepy();
            if (r < 1.8 && Reflex.safeBehind(p)) bot.ctl.back = true;
            return true;
        }
        bot.ctl.use = false;
        if (p.isUsingItem()) return true;
        // 첫 타는 팔이 닿는 끝 거리에서 (붙어서 치면 화나자마자 바로 맞음 — 방패 올릴 틈이 없음)
        if (!em.isCreepy() && shield && r < 2.3 && p.onGround() && Reflex.safeBehind(p) && ++backing < 25) { bot.ctl.back = true; return true; }
        if (r > 2.8 && Bot.safeAhead(p)) bot.ctl.fwd = true;
        if (p.onGround() && !roof && r < 3.3) { bot.ctl.jump = true; return true; }
        boolean falling = !p.onGround() && p.fallDistance > 0.05f;
        if (r <= 3.0 && bot.ctl.aimed(p, 30) && (falling || roof || p.isInWater())) {
            float before = em.getHealth();
            if (Act.attack(bot, em, 0.9f)) bot.dbg(String.format("맞붙어 타격: 체력 %.0f 충전 %.2f 거리 %.2f 내 체력 %.0f", before, ch, r, hp));
        }
        return true;
    }

    private BlockPos nook;
    private int nookSince;

    /** 5칸 안에서 옆이 가장 많이 막힌 (높이 2칸 벽) 평평한 자리. 지금 자리도 후보 */
    private static BlockPos findNook(ClientLevel l, BlockPos f) {
        BlockPos best = null;
        double bs = 0.9;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockPos c = f.offset(dx, dy, dz);
            var fl = l.getBlockState(c.below());
            if (!solid(l, c.below()) || BlockUtil.hurts(fl) || solid(l, c) || solid(l, c.above()) || !l.getBlockState(c).getFluidState().isEmpty()) continue;
            int w = 0;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) if (solid(l, c.relative(d)) && solid(l, c.relative(d).above())) w++;
            if (w == 0 || w == 4) continue;
            double sc = w - Math.sqrt(dx * dx + dz * dz) * 0.3 - Math.abs(dy) * 0.3;
            if (sc > bs) { bs = sc; best = c; }
        }
        return best;
    }

    private int corner, backing, blind;
    private int swingTick = -99, swingId = -1, faceSince;

    /**
     * 방패 받아치기: 엔더맨은 20틱마다 한 번 때림 → 방패로 막은 직후(팔을 휘두른 순간)에만 방패를 내려 한 방 치고 바로 다시 올림.
     * 방패는 5틱이면 다시 살아나므로 다음 공격 전에 항상 막는 상태가 됨.
     */
    private boolean counter(Bot bot, ClientLevel l, LocalPlayer p, EnderMan em, double r, float ch) {
        if (swingId != em.getId()) { swingId = em.getId(); swingTick = -99; faceSince = bot.ticks; }
        if (em.swinging && em.swingTime <= 1 && bot.ticks - swingTick > 6) swingTick = bot.ticks;
        int s = bot.ticks - swingTick;
        // 둘 이상 화나면 하나가 등 뒤로 돌아와 때림 → 벽을 등지고 싸움
        BlockPos f = net.damoon.bot.path.PathExec.feet(p);
        int mad = 0;
        for (Entity e : l.entitiesForRendering()) if (e instanceof EnderMan o && o.isAlive() && o.isCreepy() && o.distanceTo(p) < 10) mad++;
        if (mad >= 2) {
            if (nook == null || bot.ticks - nookSince > 20 * 8) { nook = findNook(l, f); nookSince = bot.ticks; }
            if (nook != null && !f.equals(nook) && bot.ticks - nookSince < 35) {
                info = "벽을 등지러 가는 중 (화난 놈 " + mad + ")";
                // 붙어 있으면 방패를 들고 보면서 옆걸음, 떨어져 있으면 달려감 (달려가다 등을 맞던 문제)
                double nd = Math.sqrt(nook.distToCenterSqr(p.position()));
                if (r < 4 && nd < 3 && nook.getY() == f.getY()) {
                    bot.nav.stop();
                    bot.ctl.lookAt(p, em.position().add(0, 1.0, 0));
                    bot.ctl.use = true;
                    bot.ctl.moveToward(p, Vec3.atBottomCenterOf(nook));
                    return true;
                }
                if (r >= 4 && bot.nav.go(new Goal.Block(nook.getX(), nook.getY(), nook.getZ(), false)) != Nav.R.FAILED) return true;
                bot.nav.stop();
                nook = f;
            }
        } else nook = null;
        // 뒤에서 때리는 놈이 있으면 뒤로 물러서지 말고 둘 다 앞에 오도록 가운데를 봄 (방패는 앞쪽 180도를 막음)
        Vec3 aim = em.position().add(0, 1.0, 0);
        boolean window = s <= 10 && (ch >= 0.97f || s >= 7 && ch > 0.8f);
        boolean idle = Math.min(s, bot.ticks - faceSince) > 21 && ch >= 0.95f
                && (Math.hypot(em.getX() - em.xo, em.getZ() - em.zo) < 0.03 && Math.min(s, bot.ticks - faceSince) > (r < 1.3 ? 34 : 21) || Math.min(s, bot.ticks - faceSince) > 45); // 안 때리고 서 있으면 먼저 침
        info = "엔더맨 — 방패 받아치기 (" + (int) Math.ceil(em.getHealth()) + "/40, 잡은 수 " + kills + ")";
        if ((window || idle) && r <= 3.0) {
            bot.ctl.lookAt(p, aim);
            bot.ctl.use = false;
            if (p.isUsingItem()) return true;
            float before = em.getHealth();
            if (Act.attack(bot, em, 0.8f)) {
                bot.dbg(String.format("받아치기: 체력 %.0f 충전 %.2f 휘두른 뒤 %d틱 거리 %.2f 내 체력 %.0f", before, ch, s, r, p.getHealth()));
                if (idle) faceSince = bot.ticks;
            }
            return true;
        }
        for (Entity e : l.entitiesForRendering())
            if (e instanceof EnderMan o && o != em && o.isAlive() && o.isCreepy() && o.distanceTo(p) < 4) {
                Vec3 u = em.position().subtract(p.position()).multiply(1, 0, 1).normalize(), v = o.position().subtract(p.position()).multiply(1, 0, 1).normalize();
                Vec3 mid = u.add(v);
                if (u.dot(v) < -0.5 && nook != null && f.equals(nook)) {
                    // 양옆에서 옴: 벽 반대쪽(트인 쪽)을 보면 둘 다 방패 앞
                    Vec3 out = Vec3.ZERO;
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) if (solid(l, f.relative(d)) && solid(l, f.relative(d).above())) out = out.subtract(d.getStepX(), 0, d.getStepZ());
                    if (out.length() > 0.3) mid = out;
                }
                if (mid.length() > 0.3 && u.dot(v) < 0.3) aim = p.position().add(mid.normalize().scale(3)).add(0, 1.0, 0);
                break;
            }
        bot.ctl.lookAt(p, aim);
        bot.ctl.use = true;
        // 몸이 겹치면 공격 방향이 엉뚱하게 계산돼 방패가 뚫림 → 조금 떨어짐
        if (r < 0.6 && Reflex.safeBehind(p)) bot.ctl.back = true;
        return true;
    }

    public static String last = "";

    private void set(Bot bot, Entity t) { target = t.getId(); since = bot.ticks; goal = null; backing = 0; }
}
