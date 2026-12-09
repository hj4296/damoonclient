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

/** 공통 HUD 가 읽는 게임 정보 */
public final class GameImpl implements Game {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static LocalPlayer player() { return mc().player; }

    @Override public boolean inWorld() { return mc().level != null && player() != null; }

    @Override public boolean screenOpen() { return mc().screen != null; }

    @Override public boolean debugOpen() { return debugScreen(mc()); }

    /** 지금 로그인한 계정의 UUID */
    public static java.util.UUID selfId(Minecraft mc) {
//#if MC >= 1.20.2
        return mc.getUser().getProfileId();
//#else
        return mc.getUser().getGameProfile().getId();
//#endif
    }

    public static java.util.UUID profileId(com.mojang.authlib.GameProfile p) {
//#if MC >= 1.21.9
        return p.id();
//#else
        return p.getId();
//#endif
    }

    /** 카메라 위치 */
    public static net.minecraft.world.phys.Vec3 camPos(net.minecraft.client.Camera cam) {
//#if MC >= 1.21.9
        return cam.position();
//#else
        return cam.getPosition();
//#endif
    }

    /** 엔티티 위치 (1.15 전에는 그냥 값) */
    public static double ex(Entity e) {
//#if MC >= 1.15
        return e.getX();
//#else
        return e.x;
//#endif
    }

    public static double ey(Entity e) {
//#if MC >= 1.15
        return e.getY();
//#else
        return e.y;
//#endif
    }

    public static double ez(Entity e) {
//#if MC >= 1.15
        return e.getZ();
//#else
        return e.z;
//#endif
    }

    /** 키를 누른 상태로 만들기·떼기 */
    public static void setDown(net.minecraft.client.KeyMapping k, boolean down) {
//#if MC >= 1.15
        k.setDown(down);
//#else
        ((net.damoon.core.mixin.KeyMappingAccessor) k).damoon$setDown(down);
//#endif
    }

    /** 엔티티가 월드에서 빠졌는지 */
    public static boolean removed(Entity e) {
//#if MC >= 1.17
        return e.isRemoved();
//#else
        return e.removed;
//#endif
    }

    /** F3 화면이 열려 있는지 */
    public static boolean debugScreen(Minecraft mc) {
//#if MC >= 1.20.2
        return mc.gui.getDebugOverlay().showDebugScreen();
//#else
        return mc.options.renderDebug;
//#endif
    }

    /** 게임의 '웅크리기: 토글' 설정 */
    static boolean toggleCrouch(Minecraft mc) {
//#if MC >= 1.19
        return mc.options.toggleCrouch().get();
//#elseif MC >= 1.15
        return mc.options.toggleCrouch;
//#else
        return false; // 1.14 에는 이 설정이 없음 (메뉴에서도 숨김)
//#endif
    }

    static void toggleCrouch(Minecraft mc, boolean on) {
//#if MC >= 1.19
        mc.options.toggleCrouch().set(on);
//#elseif MC >= 1.15
        mc.options.toggleCrouch = on;
//#endif
    }

//#if MC >= 1.16
    @Override public boolean firstPerson() { return mc().options.getCameraType().isFirstPerson(); }
//#else
    @Override public boolean firstPerson() { return mc().options.thirdPersonView == 0; }
//#endif

//#if MC >= 1.19.3
    @Override public int fps() { return mc().getFps(); }
//#else
    @Override public int fps() { return net.damoon.core.mixin.MinecraftAccessor.damoon$fps(); }
//#endif

    @Override
    public int ping() {
        ClientPacketListener c = mc().getConnection();
        if (c == null || player() == null) return 0;
        PlayerInfo info = c.getPlayerInfo(player().getUUID());
        return info == null ? 0 : info.getLatency();
    }

    @Override public double x() { return player() == null ? 0 : GameImpl.ex(player()); }

    @Override public double y() { return player() == null ? 0 : GameImpl.ey(player()); }

    @Override public double z() { return player() == null ? 0 : GameImpl.ez(player()); }

    @Override public float yaw() { return player() == null ? 0 : player().getYRot(); }

    @Override
    public String server() {
        if (mc().isLocalServer()) return null;
        ServerData d = mc().getCurrentServer();
        return d == null ? null : d.ip;
    }

    @Override public String playerName() { return mc().getUser().getName(); }

    static KeyMapping key(int k) {
        net.minecraft.client.Options o = mc().options;
        switch (k) {
            case KEY_FORWARD: return o.keyUp;
            case KEY_LEFT: return o.keyLeft;
            case KEY_BACK: return o.keyDown;
            case KEY_RIGHT: return o.keyRight;
            case KEY_JUMP: return o.keyJump;
            case KEY_ATTACK: return o.keyAttack;
            case KEY_USE: return o.keyUse;
            case KEY_SNEAK: return o.keyShift;
            default: return o.keySprint;
        }
    }

    @Override public boolean keyDown(int k) { return key(k).isDown(); }

    @Override
    public String keyName(int k) {
        KeyMapping m = key(k);
        String saved = m.saveString();
        if (saved.startsWith("key.mouse.")) return null;
//#if MC >= 1.16
        return m.getTranslatedKeyMessage().getString();
//#else
        return m.getTranslatedKeyMessage();
//#endif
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
        if (!(o instanceof ItemStack)) return null;
        ItemStack s = (ItemStack) o;
        if (s.isEmpty() || !s.isDamageableItem()) return null;
        return new int[]{s.getMaxDamage() - s.getDamageValue(), s.getMaxDamage()};
    }

    @Override
    public List<String[]> effects() {
        List<String[]> out = new ArrayList<>();
        LocalPlayer p = player();
        if (p == null || mc().level == null) return out;
//#if MC >= 1.20.3
        float rate = mc().level.tickRateManager().tickrate();
//#endif
        for (MobEffectInstance e : p.getActiveEffects()) {
//#if MC >= 1.20.5
            String name = e.getEffect().value().getDisplayName().getString();
//#else
            String name = e.getEffect().getDisplayName().getString();
//#endif
            int lv = e.getAmplifier() + 1;
            if (lv > 1) name += " " + (lv < ROMAN.length ? ROMAN[lv] : String.valueOf(lv));
//#if MC >= 1.20.3
            out.add(new String[]{name, MobEffectUtil.formatDuration(e, 1.0f, rate).getString()});
//#elseif MC >= 1.19.4
            out.add(new String[]{name, MobEffectUtil.formatDuration(e, 1.0f).getString()});
//#else
            out.add(new String[]{name, MobEffectUtil.formatDuration(e, 1.0f)});
//#endif
        }
        return out;
    }

    @Override public Object self() { return player(); }

    @Override public String name(Object e) { return ((Entity) e).getName().getString(); }

    @Override public float health(Object e) { return e instanceof LivingEntity ? ((LivingEntity) e).getHealth() : 0; }

    @Override public float maxHealth(Object e) { return e instanceof LivingEntity ? ((LivingEntity) e).getMaxHealth() : 20; }

    @Override public int hurtTime(Object e) { return e instanceof LivingEntity ? ((LivingEntity) e).hurtTime : 0; }

    @Override public boolean alive(Object e) { return e instanceof Entity && ((Entity) e).isAlive() && !GameImpl.removed((Entity) e); }
}
