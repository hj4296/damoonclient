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

    /** 앉아서 엔더맨이 가장 많이 보이는 (그리고 가깝고 블록이 적게 드는) 자리 */
    private BlockPos findRoof(Bot bot, ClientLevel l, LocalPlayer p, BlockPos f) {
        java.util.List<Vec3> eyes = new java.util.ArrayList<>();
        for (Entity e : l.entitiesForRendering())
            if (e instanceof EnderMan em && em.isAlive() && em.distanceTo(p) < 64) eyes.add(em.getEyePosition());
        BlockPos best = null;
        double bs = 0.3;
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
            if (score > bs) { bs = score; best = c; }
        }
        return best;
    }

    /** 할 일이 있으면 true, 근처에 잡을 엔더맨이 없으면 false (숲의 다른 곳으로) */
    public boolean tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        BlockPos f = net.damoon.bot.path.PathExec.feet(p);
        int angry = 0, calm = 0;
        EnderMan close = null, reach = null;
        double cd = 1e9, rd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof EnderMan em) || !em.isAlive()) continue;
            double d = em.distanceTo(p);
            if (!em.isCreepy()) { if (d < 50) calm++; continue; }
            if (d < 24) angry++;
            if (d < cd) { cd = d; close = em; }
            double r = Act.reach(p, em.getBoundingBox());
            if (r < rd) { rd = r; reach = em; }
        }
        Entity t = target >= 0 ? l.getEntity(target) : null;
        if (target >= 0 && t != null && !t.isAlive()) {
            kills++; lastKillTick = bot.ticks; target = -1;
            bot.log("엔더맨 처치 " + kills + " (진주 " + Inv.count(p, Items.ENDER_PEARL) + ")");
        }
        if (roof == null) {
            if (angry + calm == 0) return false;
            // 자리로 가기 전에 화난 놈이 붙으면 도끼 치명타로 맞섬
            if (close != null && cd < 5 && p.getHealth() > 8) return duel(bot);
            roof = findRoof(bot, l, p, f);
            if (roof == null) return angry > 0 || calm > 0 && ++lureFails % 4 != 0 ? duel(bot) : false;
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
            lastKillTick = bot.ticks;
            bot.log("낮은 지붕 완성 (" + (bot.ticks - roofSince) / 20 + "초) → 엔더맨 부르기");
        }
        float hp = p.getHealth();
        if (hp < 15 && (reach == null || rd > 4)) bot.reflex.forceEat = true;
        info = "낮은 지붕 밑 사냥 (잡은 수 " + kills + ", 화난 놈 " + angry + ")";
        if (reach != null && rd <= 3.0) {
            quiet = 0; unreach = 0;
            target = reach.getId();
            Inv.selectWeapon(p);
            bot.ctl.use = false;
            bot.ctl.speed = 60f;
            bot.ctl.lookAt(p, reach.position().add(0, 0.4, 0)); // 눈이 아니라 다리 (눈을 보면 순간이동)
            if (Act.attack(bot, reach, 0.95f)) bot.dbg(String.format("지붕 공격: 체력 %.0f 거리 %.2f 내 체력 %.0f", reach.getHealth(), rd, hp));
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
                    if (e instanceof EnderMan em && em.isAlive() && !em.isCreepy() && bot.ticks >= stared.getOrDefault(em.getId(), 0) && em.distanceTo(p) < bd && p.hasLineOfSight(em)) { bd = em.distanceTo(p); s = em; }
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
        if (++quiet > (angry > 0 ? 20 * 8 : 20 * 4) || bot.ticks - lastKillTick > 20 * 40) {
            bot.log("이 자리엔 더 안 옴 → 옮김 (잡은 수 " + kills + ")");
            badRoof.add(roof.asLong() >> 2);
            roof = null;
        }
        return true;
    }

    /** 지붕 없이 맞붙기: 도끼 점프 치명타 (한 방 13.5) */
    private boolean duel(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        bot.reflex.ignoreEndermenUntil = bot.ticks + 5; // 엔더맨은 여기서 직접 상대
        EnderMan near = null;
        double nd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof EnderMan em) || !em.isAlive() || !em.isCreepy()) continue;
            double d = em.distanceTo(p);
            if (d < 8 && d < nd) { nd = d; near = em; }
        }
        float hp = p.getHealth();
        if (hp < 11) resting = true;
        if (hp >= 17) resting = false;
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
        Entity t = target >= 0 ? l.getEntity(target) : null;
        if (target >= 0 && t != null && !t.isAlive()) { kills++; bot.log("엔더맨 처치 " + kills + " (진주 " + Inv.count(p, Items.ENDER_PEARL) + ")"); t = null; target = -1; }
        if (near != null && (t == null || t.distanceTo(p) > 6 && t != near)) { t = near; set(bot, t); }
        if (t != null && bot.ticks - since > 20 * 20 && t.distanceTo(p) > 5) { ignore.put(target, bot.ticks + 20 * 30); t = null; }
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
        if (r > 3.8 || !los) {
            if (r < bestR - 0.4 || em.getId() != waitId) { bestR = r; waited = 0; waitId = em.getId(); }
            if (em.isCreepy() && los && r < 8 && ++waited < 30) {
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
            if (nr == Nav.R.ARRIVED) goal = null;
            return true;
        }
        waited = 0; bestR = 99;
        bot.nav.stop();
        bot.ctl.speed = 60f;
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
        if (r > 2.5 && Bot.safeAhead(p)) bot.ctl.fwd = true;
        if (p.onGround() && !roof && r < 3.3) { bot.ctl.jump = true; return true; }
        boolean falling = !p.onGround() && p.fallDistance > 0.05f;
        if (r <= 3.0 && bot.ctl.aimed(p, 30) && (falling || roof || p.isInWater())) {
            float before = em.getHealth();
            if (Act.attack(bot, em, 0.9f)) bot.dbg(String.format("맞붙어 타격: 체력 %.0f 충전 %.2f 거리 %.2f 내 체력 %.0f", before, ch, r, hp));
        }
        return true;
    }

    private void set(Bot bot, Entity t) { target = t.getId(); since = bot.ticks; goal = null; }
}
