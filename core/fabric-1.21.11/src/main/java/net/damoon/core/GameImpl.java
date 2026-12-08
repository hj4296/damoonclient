package net.damoon.core;

import net.damoon.core.common.Game;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** 공통 HUD 가 읽는 게임 정보 (1.21.11) */
public final class GameImpl implements Game {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static LocalPlayer player() { return mc().player; }

    @Override public boolean inWorld() { return mc().level != null && player() != null; }

    @Override public boolean screenOpen() { return mc().screen != null; }

    @Override public boolean debugOpen() { return mc().gui.getDebugOverlay().showDebugScreen(); }

    @Override public boolean firstPerson() { return mc().options.getCameraType().isFirstPerson(); }

    @Override public int fps() { return mc().getFps(); }

    @Override
    public int ping() {
        ClientPacketListener c = mc().getConnection();
        if (c == null || player() == null) return 0;
        PlayerInfo info = c.getPlayerInfo(player().getUUID());
        return info == null ? 0 : info.getLatency();
    }

    @Override public double x() { return player() == null ? 0 : player().getX(); }

    @Override public double y() { return player() == null ? 0 : player().getY(); }

    @Override public double z() { return player() == null ? 0 : player().getZ(); }

    @Override public float yaw() { return player() == null ? 0 : player().getYRot(); }

    @Override
    public String server() {
        if (mc().isLocalServer()) return null;
        ServerData d = mc().getCurrentServer();
        return d == null ? null : d.ip;
    }

    @Override public String playerName() { return mc().getUser().getName(); }

    static KeyMapping key(int k) {
        var o = mc().options;
        return switch (k) {
            case KEY_FORWARD -> o.keyUp;
            case KEY_LEFT -> o.keyLeft;
            case KEY_BACK -> o.keyDown;
            case KEY_RIGHT -> o.keyRight;
            case KEY_JUMP -> o.keyJump;
            case KEY_ATTACK -> o.keyAttack;
            case KEY_USE -> o.keyUse;
            case KEY_SNEAK -> o.keyShift;
            default -> o.keySprint;
        };
    }

    @Override public boolean keyDown(int k) { return key(k).isDown(); }

    @Override
    public String keyName(int k) {
        KeyMapping m = key(k);
        String saved = m.saveString();
        if (saved.startsWith("key.mouse.")) return null;
        return m.getTranslatedKeyMessage().getString();
    }

    @Override
    public Object[] armor() {
        Object[] out = new Object[4];
        LocalPlayer p = player();
        if (p == null) return out;
        for (int i = 0; i < 4; i++) {
            ItemStack s = p.getItemBySlot(ARMOR[i]);
            out[i] = s.isEmpty() ? null : s;
        }
        return out;
    }

    @Override
    public int[] durability(Object o) {
        if (!(o instanceof ItemStack s) || s.isEmpty() || !s.isDamageableItem()) return null;
        return new int[]{s.getMaxDamage() - s.getDamageValue(), s.getMaxDamage()};
    }

    @Override
    public List<String[]> effects() {
        List<String[]> out = new ArrayList<>();
        LocalPlayer p = player();
        if (p == null || mc().level == null) return out;
        float rate = mc().level.tickRateManager().tickrate();
        for (MobEffectInstance e : p.getActiveEffects()) {
            String name = e.getEffect().value().getDisplayName().getString();
            int lv = e.getAmplifier() + 1;
            if (lv > 1) name += " " + (lv < ROMAN.length ? ROMAN[lv] : String.valueOf(lv));
            out.add(new String[]{name, MobEffectUtil.formatDuration(e, 1.0f, rate).getString()});
        }
        return out;
    }

    @Override public Object self() { return player(); }

    @Override public String name(Object e) { return ((Entity) e).getName().getString(); }

    @Override public float health(Object e) { return e instanceof LivingEntity l ? l.getHealth() : 0; }

    @Override public float maxHealth(Object e) { return e instanceof LivingEntity l ? l.getMaxHealth() : 20; }

    @Override public int hurtTime(Object e) { return e instanceof LivingEntity l ? l.hurtTime : 0; }

    @Override public boolean alive(Object e) { return e instanceof Entity en && en.isAlive() && !en.isRemoved(); }
}
