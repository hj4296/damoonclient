package net.damoon.core;

import net.damoon.core.common.Game;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.ArrayList;
import java.util.List;

/** 공통 HUD 가 읽는 게임 정보 (1.8.9) */
public final class GameImpl implements Game {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
    private final Minecraft mc = Minecraft.getMinecraft();

    private EntityPlayerSP player() { return mc.thePlayer; }

    @Override public boolean inWorld() { return mc.theWorld != null && mc.thePlayer != null; }

    @Override public boolean screenOpen() { return mc.currentScreen != null; }

    @Override public boolean debugOpen() { return mc.gameSettings.showDebugInfo; }

    @Override public boolean firstPerson() { return mc.gameSettings.thirdPersonView == 0; }

    @Override public int fps() { return Minecraft.getDebugFPS(); }

    @Override
    public int ping() {
        EntityPlayerSP p = player();
        if (p == null || p.sendQueue == null) return 0;
        NetworkPlayerInfo info = p.sendQueue.getPlayerInfo(p.getUniqueID());
        return info == null ? 0 : info.getResponseTime();
    }

    @Override public double x() { return player() == null ? 0 : player().posX; }

    @Override public double y() { return player() == null ? 0 : player().posY; }

    @Override public double z() { return player() == null ? 0 : player().posZ; }

    @Override public float yaw() { return player() == null ? 0 : player().rotationYaw; }

    @Override
    public String server() {
        if (mc.isSingleplayer() || mc.getCurrentServerData() == null) return null;
        return mc.getCurrentServerData().serverIP;
    }

    @Override public String playerName() { return mc.getSession().getUsername(); }

    KeyBinding key(int k) {
        GameSettings o = mc.gameSettings;
        switch (k) {
            case KEY_FORWARD: return o.keyBindForward;
            case KEY_LEFT: return o.keyBindLeft;
            case KEY_BACK: return o.keyBindBack;
            case KEY_RIGHT: return o.keyBindRight;
            case KEY_JUMP: return o.keyBindJump;
            case KEY_ATTACK: return o.keyBindAttack;
            case KEY_USE: return o.keyBindUseItem;
            case KEY_SNEAK: return o.keyBindSneak;
            default: return o.keyBindSprint;
        }
    }

    @Override public boolean keyDown(int k) { return key(k).isKeyDown(); }

    @Override
    public String keyName(int k) {
        int code = key(k).getKeyCode();
        return code < 0 ? null : GameSettings.getKeyDisplayString(code);
    }

    @Override
    public Object[] armor() {
        Object[] out = new Object[4];
        EntityPlayerSP p = player();
        if (p == null) return out;
//#if MC >= 1.11
        for (int i = 0; i < 4; i++) {
            ItemStack s = p.inventory.armorInventory.get(3 - i);
            out[i] = s.isEmpty() ? null : s;
        }
//#else
        for (int i = 0; i < 4; i++) out[i] = p.inventory.armorInventory[3 - i];
//#endif
        return out;
    }

    @Override
    public int[] durability(Object o) {
        if (!(o instanceof ItemStack)) return null;
        ItemStack s = (ItemStack) o;
        if (!s.isItemStackDamageable()) return null;
        return new int[]{s.getMaxDamage() - s.getItemDamage(), s.getMaxDamage()};
    }

    @Override
    public List<String[]> effects() {
        List<String[]> out = new ArrayList<String[]>();
        EntityPlayerSP p = player();
        if (p == null) return out;
        for (PotionEffect e : p.getActivePotionEffects()) {
            String name = I18n.format(e.getEffectName());
            int lv = e.getAmplifier() + 1;
            if (lv > 1) name += " " + (lv < ROMAN.length ? ROMAN[lv] : String.valueOf(lv));
//#if MC >= 1.9
            out.add(new String[]{name, Potion.getPotionDurationString(e, 1.0F)});
//#else
            out.add(new String[]{name, Potion.getDurationString(e)});
//#endif
        }
        return out;
    }

    @Override public Object self() { return player(); }

    @Override public String name(Object e) { return ((Entity) e).getName(); }

    @Override public float health(Object e) { return e instanceof EntityLivingBase ? ((EntityLivingBase) e).getHealth() : 0; }

    @Override public float maxHealth(Object e) { return e instanceof EntityLivingBase ? ((EntityLivingBase) e).getMaxHealth() : 20; }

    @Override public int hurtTime(Object e) { return e instanceof EntityLivingBase ? ((EntityLivingBase) e).hurtTime : 0; }

    @Override public boolean alive(Object e) { return e instanceof Entity && ((Entity) e).isEntityAlive(); }
}
