package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 가는 길에 챙기기: 가까이 보이는 양(침대), 거미(활), 스켈레톤·닭(화살)만 잠깐 들러 잡음. 일부러 찾아다니지는 않음 */
public final class Forage {
    public static final int WOOL = 21, ARROWS = 20;
    private final Hunter hunter;
    private LocalPlayer me;
    private int used, since;
    private boolean active;
    public String info = "";

    public Forage() {
        hunter = new Hunter(this::want, Forage::loot);
        hunter.range = 22;
    }

    public static int wool(LocalPlayer p) { return Inv.count(p, s -> s.is(ItemTags.WOOL)) + 3 * BedBomb.beds(p); }

    private static boolean loot(ItemStack s) {
        return s.is(ItemTags.WOOL) || s.is(Items.STRING) || s.is(Items.ARROW) || s.is(Items.BOW) || s.is(Items.FEATHER);
    }

    private boolean want(Entity e) {
        if (me == null || !me.hasLineOfSight(e) || e.isInWater()) return false;
        boolean bow = Inv.has(me, Items.BOW);
        int arrows = Inv.count(me, Items.ARROW);
        if (e instanceof Sheep s) return !s.isBaby() && !s.isSheared() && wool(me) < WOOL;
        if (e instanceof Spider) return !bow && Inv.count(me, Items.STRING) < 3 && me.getHealth() > 10;
        if (e instanceof Skeleton) return (arrows < ARROWS || !bow) && me.getHealth() > 14 && e.distanceTo(me) < 14;
        if (e instanceof Chicken c) return !c.isBaby() && arrows + 4 * Inv.count(me, Items.FEATHER) < ARROWS && e.distanceTo(me) < 14;
        return false;
    }

    /** 들를 것이 있으면 true */
    public boolean tick(Bot bot, int budgetTicks) {
        LocalPlayer p = me = bot.p();
        if (p.isPassenger() || p.isInWater() && !active || used > budgetTicks) return stop(bot);
        // 가위가 있으면 양은 깎음 (죽이면 1개, 깎으면 1~3개)
        if (Inv.has(p, Items.SHEARS) && wool(p) < WOOL) {
            Sheep best = null;
            for (Entity e : bot.level().entitiesForRendering())
                if (e instanceof Sheep s && s.isAlive() && want(s) && s.distanceTo(p) < 22 && (best == null || s.distanceTo(p) < best.distanceTo(p))) best = s;
            ItemEntity drop = null;
            for (Entity e : bot.level().entitiesForRendering())
                if (e instanceof ItemEntity ie && ie.getItem().is(ItemTags.WOOL) && ie.distanceTo(p) < 7 && Math.abs(ie.getY() - p.getY()) < 2.5 && ie.tickCount < 200
                        && (drop == null || ie.distanceTo(p) < drop.distanceTo(p))) drop = ie;
            if (drop != null || best != null) {
                begin(bot);
                used++;
                info = "가는 길에 양털 깎기 (" + wool(p) + "/" + WOOL + ")";
                if (drop != null) {
                    if (drop.distanceTo(p) < 2.5) { bot.nav.stop(); bot.ctl.lookYaw(p, drop.position(), 20f); bot.ctl.fwd = true; }
                    else if (bot.nav.go(new Goal.Near(drop.blockPosition(), 1.0)) == Nav.R.FAILED) bot.nav.stop();
                    return true;
                }
                if (Act.reach(p, best.getBoundingBox()) < 2.8) {
                    bot.nav.stop();
                    Inv.select(p, Inv.is(Items.SHEARS));
                    bot.ctl.lookAt(p, best.getBoundingBox().getCenter());
                    if (bot.ctl.aimed(p, 25) && p.getMainHandItem().is(Items.SHEARS) && bot.ticks % 4 == 0)
                        Minecraft.getInstance().gameMode.interact(p, best, InteractionHand.MAIN_HAND);
                } else if (bot.nav.go(new Goal.Near(best.blockPosition(), 1.6)) == Nav.R.FAILED) { bot.nav.stop(); used += 100; }
                return true;
            }
        }
        if (hunter.tick(bot) == Hunter.R.NONE) return stop(bot);
        begin(bot);
        used++;
        info = "가는 길에 챙기기 — " + hunter.info;
        return true;
    }

    private void begin(Bot bot) { if (!active) { active = true; since = bot.ticks; } }

    private boolean stop(Bot bot) {
        if (active) { active = false; bot.nav.stop(); }
        return false;
    }
}
