package net.damoon.core.common;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.UUID;

/**
 * 오프라인 계정 (런처에서 닉네임만으로 만든 계정).
 *
 * <ul>
 *   <li>정품 인증을 하는 서버: 모장 서버에 묻지 않고 바로 알기 쉬운 안내를 보여 줌</li>
 *   <li>랜(LAN): 내 월드 랜 공개와 랜 월드 찾기를 막음</li>
 *   <li>스킨: 런처에서 올린 PNG 를 내 캐릭터에 입힘 (-Ddamoon.skin, -Ddamoon.skin.model)</li>
 * </ul>
 */
public final class Offline {
    public static final String LAN_BLOCKED = "오프라인 계정은 랜(LAN) 공개를 쓸 수 없어요";
    public static final String PREMIUM_SERVER =
            "이 서버는 정품 인증을 하는 서버예요. 오프라인 계정으로는 정품 인증을 꺼 둔 서버에만 들어갈 수 있어요.";

    private static volatile boolean active;
    private static volatile boolean detected;
    private static byte[] skin;
    private static boolean skinRead;

    private Offline() {}

    /** 게임이 켜질 때 한 번: 런처가 알려 줬거나, 계정 UUID 가 오프라인 방식(버전 3)이면 오프라인 */
    public static void detect(UUID account) {
        active = Boolean.getBoolean("damoon.offline") || (account != null && account.version() == 3);
        detected = true;
        if (active) System.out.println("[Damoon] 오프라인 계정: 랜 공개·랜 월드 찾기를 막고, 정품 서버 안내를 켭니다");
    }

    public static boolean active() {
        return detected ? active : Boolean.getBoolean("damoon.offline");
    }

    /** 이 계정이 오프라인 계정 본인인지 (스킨을 입힐 대상) */
    public static boolean isSelf(UUID id, UUID self) {
        return active() && id != null && id.equals(self);
    }

    /** 얇은 팔(알렉스) 모델인지 */
    public static boolean slim() {
        return "slim".equals(System.getProperty("damoon.skin.model"));
    }

    /** 런처에서 올린 스킨 PNG (없거나 못 읽으면 null) */
    public static synchronized byte[] skin() {
        if (skinRead) return skin;
        skinRead = true;
        String path = System.getProperty("damoon.skin");
        if (!active() || path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.isFile() || f.length() > 256 * 1024) return null;
        try {
            InputStream in = new FileInputStream(f);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                skin = out.toByteArray();
            } finally {
                in.close();
            }
        } catch (Exception e) {
            System.out.println("[Damoon] 스킨 파일을 읽지 못했어요: " + e);
        }
        return skin;
    }
}
