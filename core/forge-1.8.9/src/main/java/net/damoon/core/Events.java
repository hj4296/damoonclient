package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Combat;
import net.damoon.core.common.Cps;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Offline;
import net.damoon.core.common.Perf;
import net.damoon.core.common.hud.Hud;
import net.damoon.core.common.ui.MenuUi;
import net.damoon.core.common.ui.TitleUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiShareToLan;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public class Events {
    private final Minecraft mc = Minecraft.getMinecraft();

    private boolean boostApplied;
    private boolean zooming, smoothSet, prevSmooth;
    private float zoomCurrent = 1f;
    private boolean fullbrightApplied;
    private float prevGamma = 0.5f;
    private boolean sprintHeld;
    private boolean sneakToggled, sneakWasDown;
    private boolean offlineChecked;

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (!offlineChecked) {
            offlineChecked = true;
            java.util.UUID id = null;
            try {
                id = Minecraft.getMinecraft().getSession().getProfile().getId();
            } catch (Exception ignored) {
                // UUID 를 못 읽으면 런처가 준 값만 봄
            }
            Offline.detect(id);
        }
        Damoon.tick();
        OldSneak.tick(mc);
        if (!boostApplied) {
            boostApplied = true;
            Damoon.platform.applyFpsBoost(Cfg.on("fpsboost"));
        }

        if (DamoonCore.menuKey.isPressed() && mc.currentScreen == null) Damoon.open(new MenuUi(), null);

        // 줌
        boolean want = Cfg.on("zoom") && mc.currentScreen == null && mc.thePlayer != null
                && DamoonCore.zoomKey.getKeyCode() != 0 && DamoonCore.zoomKey.isKeyDown();
        if (want && !zooming && Cfg.flag("zoom", "smooth")) {
            prevSmooth = mc.gameSettings.smoothCamera;
            mc.gameSettings.smoothCamera = true;
            smoothSet = true;
        } else if (!want && zooming) {
            if (smoothSet) mc.gameSettings.smoothCamera = prevSmooth;
            smoothSet = false;
        }
        zooming = want;

        // 풀브라이트
        if (Cfg.on("fullbright") && !fullbrightApplied) {
            prevGamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 100f;
            fullbrightApplied = true;
        } else if (!Cfg.on("fullbright") && fullbrightApplied) {
            mc.gameSettings.gammaSetting = Math.min(1f, prevGamma);
            fullbrightApplied = false;
        }

        Freelook.tick(mc);
        Culling.tick(mc);
        Bench.tick(mc);

        // 항상 달리기
        int sprintKey = mc.gameSettings.keyBindSprint.getKeyCode();
        if (Cfg.on("togglesprint") && mc.thePlayer != null && mc.currentScreen == null) {
            KeyBinding.setKeyBindState(sprintKey, true);
            sprintHeld = true;
        } else if (sprintHeld) {
            sprintHeld = false;
            if (!Cfg.on("togglesprint")) KeyBinding.setKeyBindState(sprintKey, false);
        }

        // 토글 웅크리기: 웅크리기 키를 누를 때마다 켜고 끔
        int sneakKey = mc.gameSettings.keyBindSneak.getKeyCode();
        boolean down = mc.currentScreen == null && physicallyDown(sneakKey);
        if (Cfg.on("togglesneak") && mc.thePlayer != null) {
            if (down && !sneakWasDown) sneakToggled = !sneakToggled;
            if (mc.currentScreen == null) KeyBinding.setKeyBindState(sneakKey, sneakToggled || down);
        } else if (sneakToggled) {
            sneakToggled = false;
            KeyBinding.setKeyBindState(sneakKey, down);
        }
        sneakWasDown = down;
    }

    private static boolean physicallyDown(int code) {
        if (code == 0) return false;
        return code < 0 ? Mouse.isButtonDown(code + 100) : Keyboard.isKeyDown(code);
    }

    /** 프레임마다: 가려짐 계산에 쓸 카메라 위치 */
    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent e) {
        Culling.frame(mc, e.partialTicks);
    }

    @SubscribeEvent
    public void onFov(EntityViewRenderEvent.FOVModifier e) {
        float level = (float) Math.max(1.5, Math.min(50.0, Cfg.rawNum("set.zoom.level", 4.0)));
        float target = zooming ? level : 1f;
        zoomCurrent += (target - zoomCurrent) * 0.35f;
        if (Math.abs(zoomCurrent - target) < 0.001f) zoomCurrent = target;
        e.setFOV(e.getFOV() / zoomCurrent);
    }

    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        if (e.buttonstate) Cps.click(e.button);
        if (zooming && e.dwheel != 0) {
            if (Cfg.flag("zoom", "scroll")) {
                double z = Cfg.rawNum("set.zoom.level", 4.0) * (e.dwheel > 0 ? 1.2 : 1 / 1.2);
                Cfg.raw("set.zoom.level", String.valueOf(Math.max(1.5, Math.min(50.0, z))));
            }
            e.setCanceled(true);
        }
        // 1.7 애니메이션: 막는 중·먹는 중에 왼쪽 클릭하면 휘두르는 모습을 보여 줌 (화면에만)
        EntityPlayerSP p = mc.thePlayer;
        if (e.button == 0 && e.buttonstate && p != null && mc.currentScreen == null && p.isUsingItem() && Cfg.on("oldanim")) {
            ItemStack held = p.getHeldItem();
            boolean block = held != null && held.getItemUseAction() == EnumAction.BLOCK;
            if (block ? Cfg.flag("oldanim", "blockhit") : Cfg.flag("oldanim", "usingswing")) {
                if (!p.isSwingInProgress || p.swingProgressInt >= 3 || p.swingProgressInt < 0) {
                    p.swingProgressInt = -1;
                    p.isSwingInProgress = true;
                }
            }
        }
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL) return;
        DrawImpl d = new DrawImpl(Perf.fastRender);
        try {
            Hud.render(d, Damoon.game);
        } finally {
            d.flush();
        }
    }

    @SubscribeEvent
    public void onOverlayPre(RenderGameOverlayEvent.Pre e) {
        if (e.type == RenderGameOverlayEvent.ElementType.CROSSHAIRS && Cfg.on("crosshair") && !mc.gameSettings.showDebugInfo) {
            e.setCanceled(true);
        }
    }

    /** 오프라인 계정: 일시정지 화면의 '랜에 공개' 버튼을 끔 */
    @SubscribeEvent
    public void onGuiInit(GuiScreenEvent.InitGuiEvent.Post e) {
        if (!(e.gui instanceof GuiIngameMenu) || !Offline.active()) return;
        for (GuiButton b : e.buttonList) {
            if (isLanButton(b)) {
                b.enabled = false;
                lanButton = b;
            }
        }
    }

    private GuiButton lanButton;

    @SubscribeEvent
    public void onGuiDraw(GuiScreenEvent.DrawScreenEvent.Post e) {
        if (!(e.gui instanceof GuiIngameMenu) || !Offline.active()) return;
        GuiButton b = lanButton;
        if (b != null && b.visible && e.mouseX >= b.xPosition && e.mouseY >= b.yPosition
                && e.mouseX < b.xPosition + b.width && e.mouseY < b.yPosition + b.height) {
            Minecraft mc = Minecraft.getMinecraft();
            GuiUtils.drawHoveringText(java.util.Collections.singletonList(Offline.LAN_BLOCKED),
                    e.mouseX, e.mouseY, e.gui.width, e.gui.height, -1, mc.fontRendererObj);
        }
    }

    private static boolean isLanButton(GuiButton b) {
        return b.id == 7 && I18n.format("menu.shareToLan").equals(b.displayString);
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent e) {
        if (e.gui instanceof GuiShareToLan && Offline.active()) {
            e.setCanceled(true);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.ingameGUI != null) {
                mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(EnumChatFormatting.RED + Offline.LAN_BLOCKED));
            }
            return;
        }
        if (Cfg.on("custommenu") && e.gui instanceof GuiMainMenu) {
            TitleUi ui = new TitleUi();
            ui.parent = null;
            e.gui = new DamoonScreen(ui);
        } else if (!Cfg.on("custommenu") && e.gui instanceof DamoonScreen && ((DamoonScreen) e.gui).ui instanceof TitleUi) {
            e.gui = new GuiMainMenu();
        }
    }

    /** 때릴 때: 리치·콤보·상대 정보 기록 */
    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (e.entityPlayer != mc.thePlayer || e.target == null) return;
        Vec3 eye = mc.thePlayer.getPositionEyes(1f);
        MovingObjectPosition hit = mc.objectMouseOver;
        Vec3 point = hit != null && hit.entityHit == e.target && hit.hitVec != null ? hit.hitVec
                : new Vec3(e.target.posX, e.target.posY + e.target.height / 2, e.target.posZ);
        Combat.onAttack(e.target, eye.distanceTo(point));
    }

    /** 다문 최적화: 먼 이름표 숨기기 */
    @SubscribeEvent
    public void onNameTag(RenderLivingEvent.Specials.Pre<EntityLivingBase> e) {
        if (!Perf.nametags || mc.getRenderViewEntity() == null) return;
        if (Perf.hideNametag(e.entity.getDistanceSqToEntity(mc.getRenderViewEntity()))) e.setCanceled(true);
    }
}
