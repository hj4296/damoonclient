package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 피글린 교환: 금 투구를 쓰고 금 주괴를 던져 주면 6초 뒤 물건을 줌 (엔더 진주·흑요석·화염구 등).
 * 진주는 금 1개당 평균 0.065개(10/459 확률로 2~4개)라 주력이 아니라, 금이 있고 피글린이 곁에 있을 때의 보조 수단.
 */
public final class Barter {
    private int nextThrow, since, thrown;
    private Entity last;
    private final java.util.Map<Integer, Integer> gave = new java.util.HashMap<>();
    private final java.util.Map<Integer, Integer> lootTime = new java.util.HashMap<>();
    public String info = "";

    public static int gold(LocalPlayer p) { return Inv.count(p, Items.GOLD_INGOT); }

    private static boolean wants(ItemStack s) {
        return s.is(Items.ENDER_PEARL) || s.is(Items.OBSIDIAN) || s.is(Items.FIRE_CHARGE) || s.is(Items.STRING) || s.is(Items.SPECTRAL_ARROW) || s.is(Items.IRON_BOOTS);
    }

    /** 교환 중이면 true (할 게 없으면 false) */
    public boolean tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (!p.getItemBySlot(EquipmentSlot.HEAD).is(Items.GOLDEN_HELMET)) return false;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof ItemEntity ie) || !wants(ie.getItem()) || ie.distanceTo(p) > 10 || ie.distanceTo(p) < 0.8) continue;
            if (lootTime.merge(ie.getId(), 1, Integer::sum) > 20 * 8) continue;
            info = "교환한 물건 줍는 중: " + ie.getItem().getHoverName().getString();
            Nav.R r = bot.nav.go(new Goal.Near(ie.blockPosition(), 1.0));
            if (r == Nav.R.ARRIVED) { bot.ctl.lookYaw(p, ie.position(), 20f); bot.ctl.fwd = true; }
            if (r == Nav.R.FAILED) { bot.nav.stop(); continue; }
            return true;
        }
        // 준 금을 다 살펴볼 때까지(6초) 그 자리에서 기다림
        boolean pending = false;
        for (int t : gave.values()) if (bot.ticks - t < 20 * 8) pending = true;
        if (gold(p) == 0 && !pending) return false;
        Piglin best = null;
        double bd = 1e9;
        for (Entity e : l.entitiesForRendering()) {
            if (!(e instanceof Piglin g) || !g.isAlive() || g.isBaby() || g.distanceTo(p) > 20 || Math.abs(g.getY() - p.getY()) > 5) continue;
            if (g.isAggressive() && g.getTarget() == p) return false;
            if (g.getOffhandItem().is(Items.GOLD_INGOT) || bot.ticks - gave.getOrDefault(g.getId(), -9999) < 20 * 7) continue;
            double d = g.distanceTo(p);
            if (d < bd) { bd = d; best = g; }
        }
        if (best == null || gold(p) == 0) {
            if (!pending) return false;
            info = "피글린이 금을 살펴보는 중 (준 금 " + thrown + ")";
            bot.nav.stop();
            return true;
        }
        info = "피글린과 교환 (남은 금 " + gold(p) + ")";
        if (bd > 4 || !p.hasLineOfSight(best)) {
            if (since == 0 || last != best) { since = bot.ticks; last = best; }
            if (bot.ticks - since > 20 * 15 || bot.nav.go(new Goal.Near(best.blockPosition(), 2.5)) == Nav.R.FAILED) { bot.nav.stop(); gave.put(best.getId(), bot.ticks + 20 * 60); since = 0; }
            return true;
        }
        bot.nav.stop();
        since = 0;
        bot.ctl.lookAt(p, best.position().add(0, 0.6, 0));
        if (bot.ticks < nextThrow || !bot.ctl.aimed(p, 12) || !Inv.select(p, Inv.is(Items.GOLD_INGOT)) || !p.getMainHandItem().is(Items.GOLD_INGOT)) return true;
        // 직접 건네주기(우클릭)가 던지기보다 정확함
        if (Act.reach(p, best.getBoundingBox()) <= 3.0)
            net.minecraft.client.Minecraft.getInstance().gameMode.interact(p, best, InteractionHand.MAIN_HAND);
        else p.drop(false);
        p.swing(InteractionHand.MAIN_HAND);
        gave.put(best.getId(), bot.ticks);
        nextThrow = bot.ticks + 8;
        if (thrown++ == 0) bot.log("피글린 교환 시작 (금 " + (gold(p) + 1) + "개)");
        return true;
    }
}
