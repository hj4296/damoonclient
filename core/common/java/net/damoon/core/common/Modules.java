package net.damoon.core.common;

import net.damoon.core.common.Module.Category;
import net.damoon.core.common.ui.Icons;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 다문 클라이언트의 모든 모드 (메뉴에 나오는 순서) */
public final class Modules {
    private static final List<Module> ALL = new ArrayList<Module>();

    private Modules() {}

    private static Module hud(String id, String name, String desc, String[] icon, boolean def) {
        Module m = new Module(id, name, desc, Category.HUD, icon, def, true);
        ALL.add(m);
        return m;
    }

    private static Module mod(String id, String name, String desc, Category c, String[] icon, boolean def) {
        Module m = new Module(id, name, desc, c, icon, def, false);
        ALL.add(m);
        return m;
    }

    static {
        // ---------- 전투 (맨 앞: 1.7 애니메이션은 필수) ----------
        // 1.7 애니메이션 = 1.7 시절 웅크리기만 (손 동작·칼 막기 등은 바꾸지 않음)
        mod("oldanim", "1.7 애니메이션", "1.7 시절처럼 웅크리기", Category.COMBAT, Icons.SNEAK, true)
                .recommended()
                // 1.8.9: 화면만 바뀜. 1.21: 웅크린 몸이 실제로 더 낮아서 화면을 올리면 조준도 같이 올려야 함 → 서버 판정에 닿으므로 기본은 끔
                .add(Setting.bool("sneak", "1.7 웅크리기 (부드럽게 앉고 천천히 일어나기)", true).only("1.8.9~1.12.2"))
                .add(Setting.bool("sneakheight", "1.7 웅크리기 (화면·조준이 조금만 내려감)", false).only("!1.8.9~1.12.2"));
        mod("crosshair", "십자선 꾸미기", "모양·색·크기를 바꾼 나만의 십자선", Category.COMBAT, Icons.CROSSHAIR, false)
                .add(Setting.choice("shape", "모양", 0, "십자", "점", "원", "십자 + 점", "T자"))
                .add(Setting.color("color", "색", 0))
                .add(Setting.slider("size", "크기", 2, 12, 1, 5, ""))
                .add(Setting.slider("gap", "가운데 간격", 0, 6, 1, 2, ""))
                .add(Setting.slider("thick", "두께", 1, 3, 1, 1, ""))
                .add(Setting.bool("outline", "검은 테두리", true));

        // ---------- 화면 표시 (HUD) ----------
        hud("fps", "FPS 표시", "1초에 그리는 화면 수", Icons.BARS, true);
        hud("cps", "CPS 표시", "1초 동안 누른 클릭 수 (왼쪽 | 오른쪽)", Icons.MOUSE, true);
        hud("ping", "핑 표시", "서버와 주고받는 데 걸리는 시간", Icons.SIGNAL, true);
        hud("coords", "좌표·방향", "XYZ 좌표와 바라보는 방향", Icons.PIN, true)
                .add(Setting.bool("direction", "방향 줄 보기", true));
        hud("keystrokes", "키스트로크", "누르는 키를 화면에 보여 줘요", Icons.KEYS, true)
                .add(Setting.bool("mouse", "마우스 버튼 + CPS", true))
                .add(Setting.bool("space", "스페이스바", true));
        hud("armor", "갑옷 상태", "입은 갑옷과 남은 내구도", Icons.ARMOR, true)
                .add(Setting.choice("layout", "배치", 0, "세로", "가로"));
        hud("potions", "포션 효과", "걸린 효과와 남은 시간", Icons.POTION, true);
        hud("clock", "시계", "지금 시각", Icons.CLOCK, false)
                .add(Setting.bool("h24", "24시간제", true))
                .add(Setting.bool("seconds", "초까지 보기", false));
        hud("speed", "이동 속도", "1초에 움직인 블록 수", Icons.SPEED, false);
        hud("memory", "메모리", "게임이 쓰고 있는 메모리", Icons.CHIP, false);
        hud("server", "서버 주소", "지금 접속한 서버", Icons.GLOBE, false);
        hud("compass", "나침반 띠", "화면 위에 방위를 띠로 보여 줘요", Icons.COMPASS, false);
        hud("reach", "리치 표시", "마지막으로 때린 상대까지의 거리", Icons.RULER, false);
        hud("combo", "콤보", "맞지 않고 연속으로 때린 횟수", Icons.COMBO, false);
        hud("target", "상대 정보", "때린 상대의 이름과 체력", Icons.TARGET, false);

        // ---------- 화면 효과 ----------
        mod("zoom", "줌", "누르고 있으면 확대, 휠로 배율 조절", Category.VISUAL, Icons.ZOOM, true).key("C")
                .add(Setting.bool("smooth", "부드러운 카메라", true))
                .add(Setting.bool("scroll", "휠로 배율 조절", true));
        mod("freelook", "자유 시점", "누르는 동안 몸은 그대로 두고 주변 둘러보기", Category.VISUAL, Icons.EYE, true).key("왼쪽 Alt")
                .add(Setting.bool("third", "3인칭으로 보기", true));
        mod("fullbright", "풀브라이트", "어두운 곳도 대낮처럼 환하게", Category.VISUAL, Icons.SUN, false);
        mod("lowfire", "낮은 불꽃", "불이 붙었을 때 화면을 가리는 불꽃을 낮게", Category.VISUAL, Icons.FLAME, true)
                .only("!1.14.*")
                .add(Setting.slider("height", "내리는 정도", 0.05, 0.4, 0.05, 0.2, ""));
        mod("nohurtcam", "흔들림 없애기", "맞을 때 화면이 흔들리지 않게", Category.VISUAL, Icons.CAMERA, false);
        mod("motionblur", "모션 블러", "고개를 돌리거나 움직일 때 화면이 부드럽게 번져 보여요", Category.VISUAL, Icons.WAVE, false)
                .add(Setting.slider("strength", "세기", 1, 10, 1, 5, ""));

        // ---------- 편의 ----------
        mod("togglesprint", "항상 달리기", "달리기 키를 누르지 않아도 계속 달려요", Category.UTIL, Icons.RUN, false);
        mod("togglesneak", "토글 웅크리기", "웅크리기 키를 한 번 누르면 계속 웅크려요", Category.UTIL, Icons.SNEAK, false)
                .only("!1.14.*");
        mod("custommenu", "다문 메인 메뉴", "게임 첫 화면을 다문 클라이언트 화면으로", Category.UTIL, Icons.HOME, true);

        // ---------- 최적화 ----------
        mod("fpsboost", "FPS 부스트", "무거운 그래픽 설정을 한 번에 가볍게 바꿔요", Category.PERF, Icons.ROCKET, true)
                .recommended()
                .add(Setting.bool("clouds", "구름 끄기", true))
                .add(Setting.bool("shadows", "엔티티 그림자 끄기", true))
                .add(Setting.bool("particles", "파티클 최소", false))
                .add(Setting.bool("mipmap", "밉맵 끄기", true))
                .add(Setting.bool("vsync", "수직 동기화 끄기", true))
                .add(Setting.bool("unlimited", "최대 FPS 제한 없애기", true))
                .add(Setting.bool("fast", "빠른 그래픽 (나뭇잎을 가볍게)", true))
                .add(Setting.bool("biomeblend", "바이옴 색 섞기 끄기", true).only("!1.8.9~1.12.2"))
                .add(Setting.bool("vbo", "VBO 켜기 (그래픽 카드로 빠르게)", true).only("1.8.9~1.12.2"))
                .add(Setting.bool("smooth", "부드러운 조명 끄기", false).only("1.8.9~1.12.2"));
        mod("renderscale", "렌더 해상도 자동 조절", "FPS가 목표보다 낮으면 월드만 조금 낮은 해상도로 그려서 FPS를 크게 올려요. HUD·글자는 그대로 또렷해요", Category.PERF, Icons.MONITOR, true)
                .recommended()
                .add(Setting.bool("auto", "자동 조절", true))
                .add(Setting.slider("target", "목표 FPS", 30, 240, 10, 60, " FPS"))
                .add(Setting.slider("min", "가장 낮은 해상도 (자동)", 30, 100, 5, 60, "%"))
                .add(Setting.slider("fixed", "고정 해상도 (자동을 끄면)", 30, 100, 5, 100, "%"));
        mod("fastrender", "빠른 그리기 엔진", "몹·파티클 밝기 계산을 틱마다 한 번으로 줄이고, 쓸데없는 화면 덧그리기를 건너뛰어요", Category.PERF, Icons.CHIP, true)
                .recommended();
        mod("entitydist", "엔티티 거리 제한", "멀리 있는 몹·아이템은 그리지 않아서 FPS를 올려요", Category.PERF, Icons.MOB, true)
                .recommended()
                .add(Setting.slider("mobs", "몹 거리", 16, 128, 8, 40, "칸"))
                .add(Setting.slider("items", "아이템·기타 거리", 4, 64, 4, 16, "칸"))
                .add(Setting.slider("players", "플레이어 거리", 16, 128, 8, 64, "칸"))
                .add(Setting.bool("nametags", "먼 이름표 숨기기", true));
        mod("particles", "파티클 줄이기", "파티클 수와 거리를 제한해서 싸울 때 끊김을 줄여요", Category.PERF, Icons.SPARKLE, true)
                .recommended()
                .add(Setting.slider("max", "최대 개수", 100, 4000, 100, 800, "개"))
                .add(Setting.slider("distance", "보이는 거리", 8, 32, 2, 24, "칸"))
                .add(Setting.bool("view", "화면 뒤쪽 파티클은 그리지 않기", true));
        mod("occlusion", "가려진 것 숨기기", "벽·땅 뒤에 가려 안 보이는 몹·아이템·상자는 그리지 않아요", Category.PERF, Icons.EYE, true)
                .recommended()
                .add(Setting.bool("entities", "몹·아이템", true))
                .add(Setting.bool("blockentities", "상자·표지판 같은 블록 엔티티", true));
        mod("tickcull", "안 보이는 엔티티 쉬게 하기", "멀거나 가려져서 안 그리는 몹·아이템은 움직임 계산을 쉬어요", Category.PERF, Icons.MOB, true);
        mod("blockent", "블록 엔티티 거리 제한", "멀리 있는 상자·표지판·현수막·머리는 그리지 않아요", Category.PERF, Icons.CHEST, true)
                .add(Setting.slider("distance", "거리", 8, 64, 4, 32, "칸"));
        mod("bgfps", "백그라운드 FPS 제한", "다른 창을 볼 때·메뉴에서는 FPS를 낮춰 컴퓨터를 쉬게 해요", Category.PERF, Icons.MOON, true)
                .add(Setting.slider("inactive", "다른 창을 볼 때", 5, 60, 5, 15, " FPS"))
                .add(Setting.slider("menu", "메뉴 화면에서", 30, 240, 10, 60, " FPS"));
        mod("leaves", "나뭇잎 최적화", "다른 나뭇잎에 가려 안 보이는 나뭇잎 면은 그리지 않아요. 숲에서 FPS가 많이 올라요", Category.PERF, Icons.TREE, true);
        mod("animtex", "움직이는 텍스처 줄이기", "물·용암·불의 움직임 갱신을 줄여요", Category.PERF, Icons.WAVE, true)
                .only("1.8.9~1.12.2")
                .add(Setting.slider("every", "갱신 간격", 2, 10, 1, 3, "틱"));
    }

    /** 이 버전에서 쓸 수 있는 모드만 */
    public static List<Module> all() {
        List<Module> out = new ArrayList<Module>();
        for (Module m : ALL) if (m.available()) out.add(m);
        return Collections.unmodifiableList(out);
    }

    public static Module get(String id) {
        for (Module m : ALL) if (m.id.equals(id)) return m;
        return null;
    }

    /** 버전 제한 문자열 검사 ("1.8.9", "!1.8.9", "1.21.1,1.21.11", "1.14.*", "1.8.9~1.12.2" = 두 버전 사이) */
    static boolean matches(String only) {
        if (only == null || Damoon.platform == null) return true;
        String v = Damoon.platform.mcVersion();
        boolean not = only.startsWith("!");
        String list = not ? only.substring(1) : only;
        boolean hit = false;
        for (String s : list.split(",")) {
            s = s.trim();
            // "1.14.*" = 1.14 로 시작하는 모든 버전
            int t = s.indexOf('~');
            if (t >= 0) {
                if (compare(v, s.substring(0, t)) >= 0 && compare(v, s.substring(t + 1)) <= 0) hit = true;
            } else if (s.endsWith(".*") ? v.equals(s.substring(0, s.length() - 2)) || v.startsWith(s.substring(0, s.length() - 1)) : s.equals(v)) hit = true;
        }
        return not != hit;
    }

    /** 마인크래프트 버전 비교 (1.8.9 < 1.12.2 < 26.1) */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
