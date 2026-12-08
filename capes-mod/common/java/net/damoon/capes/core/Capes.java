package net.damoon.capes.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 모든 망토: 버전과 상관없는 부분 (설정, 망토 그림 받기, 망토 공유 서버).
 *
 * <p>내 망토: 설정에 저장된 망토를 내 캐릭터에 그립니다.
 * <p>다른 사람 망토: 공유 서버에서 그 사람이 고른 망토를 받아 그립니다 (그 사람도 이 모드나 다문 클라이언트를 써야 함).
 * <p>내가 고른 망토는 정품 인증(모장 세션 서버 joinServer → 서버가 hasJoined로 확인)을 거쳐 공유 서버에 올립니다.
 */
public final class Capes {
    public static final String MOD_ID = "allcapes";
    public static final String VERSION = "1.0.1";
    /** 망토 공유 서버. 설정 파일의 server= 로 바꿀 수 있음 */
    public static final String DEFAULT_SERVER = "https://damoon-capes.gimboltz.workers.dev";

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long LOOKUP_TTL = 10 * 60 * 1000L;   // 다른 사람 망토를 다시 물어보는 간격
    private static final long RETRY_AFTER_FAIL = 60 * 1000L;
    private static final Pattern UUID_HASH = Pattern.compile("\"([0-9a-f]{32})\"\\s*:\\s*\"([0-9a-f]{64})\"");
    private static final Pattern NAME_HASH = Pattern.compile("\"([a-z0-9_]{1,16})\"\\s*:\\s*\"([0-9a-f]{64})\"");

    private static Platform platform;
    private static final Properties P = new Properties();
    private static volatile boolean ready;

    private static ScheduledExecutorService worker;   // 서버 통신 (순서대로)
    private static ExecutorService downloads;          // 망토 그림 받기
    private static ScheduledFuture<?> pendingSync;
    private static ScheduledFuture<?> pendingLookup;

    /** 상태 문구 (망토 화면 아래에 표시) */
    private static volatile String status = "";

    private Capes() {}

    /* ======================================================================
     * 시작
     * ====================================================================== */

    public static synchronized void init(Platform p) {
        if (ready) return;
        platform = p;
        Cape.load();
        loadConfig();
        worker = Executors.newSingleThreadScheduledExecutor(daemon("AllCapes-Net"));
        downloads = Executors.newFixedThreadPool(3, daemon("AllCapes-Download"));
        ready = true;
        log("모든 망토 " + VERSION + " 준비 완료 (망토 " + Cape.all().size() + "개)", null);
        scheduleSync(3000);
    }

    private static ThreadFactory daemon(final String name) {
        return new ThreadFactory() {
            private int n;
            public synchronized Thread newThread(Runnable r) {
                Thread t = new Thread(r, name + "-" + (++n));
                t.setDaemon(true);
                return t;
            }
        };
    }

    static void log(String msg, Throwable t) {
        if (platform != null) platform.log(msg, t);
        else {
            System.out.println("[AllCapes] " + msg);
            if (t != null) t.printStackTrace();
        }
    }

    /* ======================================================================
     * 설정 (config/allcapes.properties)
     * ====================================================================== */

    private static File configFile() {
        return new File(platform.gameDir(), "config/allcapes.properties");
    }

    private static void loadConfig() {
        File f = configFile();
        if (!f.exists()) return;
        Reader r = null;
        try {
            r = new InputStreamReader(new FileInputStream(f), UTF8);
            P.load(r);
        } catch (Exception e) {
            log("설정을 읽지 못했습니다", e);
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) {}
        }
    }

    private static synchronized void saveConfig() {
        File f = configFile();
        Writer w = null;
        try {
            f.getParentFile().mkdirs();
            w = new OutputStreamWriter(new FileOutputStream(f), UTF8);
            P.store(w, "All Capes (모든 망토)");
        } catch (Exception e) {
            log("설정 저장 실패", e);
        } finally {
            if (w != null) try { w.close(); } catch (Exception ignored) {}
        }
    }

    private static String server() {
        String s = P.getProperty("server", DEFAULT_SERVER).trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** 내가 고른 망토 (없으면 null = 원래 망토) */
    public static Cape selected() {
        return Cape.byKey(P.getProperty("selected", ""));
    }

    /** 망토 고르기. null = 원래 망토 */
    public static void select(Cape cape) {
        P.setProperty("selected", cape == null ? "" : cape.key);
        saveConfig();
        if (cape != null) texture(cape);
        scheduleSync(1500);
    }

    /** 다른 사람(이 모드 사용자)의 망토도 보기 */
    public static boolean showOthers() {
        return !"false".equals(P.getProperty("showOthers"));
    }

    public static void setShowOthers(boolean on) {
        P.setProperty("showOthers", String.valueOf(on));
        saveConfig();
    }

    public static String status() {
        return status;
    }

    /* ======================================================================
     * 망토 그림
     * ====================================================================== */

    private enum Tex { LOADING, READY, FAILED }

    private static final ConcurrentHashMap<String, Tex> TEXTURES = new ConcurrentHashMap<String, Tex>();
    private static final ConcurrentHashMap<String, Long> FAILED_AT = new ConcurrentHashMap<String, Long>();

    /** 텍스처가 준비됐으면 true. 아직이면 받기 시작하고 false */
    public static boolean texture(final Cape cape) {
        if (!ready || cape == null) return false;
        Tex t = TEXTURES.get(cape.hash);
        if (t == Tex.READY) return true;
        if (t == Tex.LOADING) return false;
        if (t == Tex.FAILED) {
            Long at = FAILED_AT.get(cape.hash);
            if (at != null && System.currentTimeMillis() - at < RETRY_AFTER_FAIL) return false;
        }
        if (TEXTURES.put(cape.hash, Tex.LOADING) == Tex.LOADING) return false;
        downloads.execute(new Runnable() {
            public void run() {
                try {
                    final byte[] png = pngBytes(cape);
                    platform.runOnMainThread(new Runnable() {
                        public void run() {
                            try {
                                platform.registerTexture(cape.hash, png);
                                TEXTURES.put(cape.hash, Tex.READY);
                            } catch (Exception e) {
                                failed(cape, e);
                            }
                        }
                    });
                } catch (Exception e) {
                    failed(cape, e);
                }
            }
        });
        return false;
    }

    /** 그림 받기에 실패했으면 true (화면 표시용) */
    public static boolean failed(Cape cape) {
        return TEXTURES.get(cape.hash) == Tex.FAILED;
    }

    private static void failed(Cape cape, Exception e) {
        TEXTURES.put(cape.hash, Tex.FAILED);
        FAILED_AT.put(cape.hash, System.currentTimeMillis());
        log("망토 그림을 받지 못했습니다: " + cape.english + " (" + e + ")", null);
    }

    /** 디스크 캐시 → 없으면 textures.minecraft.net 에서 받기 */
    private static byte[] pngBytes(Cape cape) throws Exception {
        File dir = new File(platform.gameDir(), "allcapes/cache");
        File f = new File(dir, cape.hash + ".png");
        if (f.isFile() && f.length() > 8) {
            byte[] b = readAll(new FileInputStream(f));
            if (isPng(b)) return b;
        }
        byte[] b = http("GET", cape.url(), null);
        if (!isPng(b)) throw new IllegalStateException("PNG가 아님");
        try {
            dir.mkdirs();
            OutputStream o = new FileOutputStream(f);
            try { o.write(b); } finally { o.close(); }
        } catch (Exception e) {
            log("망토 그림 캐시 저장 실패", e);
        }
        return b;
    }

    private static boolean isPng(byte[] b) {
        return b != null && b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
    }

    /* ======================================================================
     * 누가 어떤 망토를 쓰는지
     * ====================================================================== */

    private static final class Entry {
        final String key;   // "" = 없음
        final long at;
        Entry(String key, long at) { this.key = key; this.at = at; }
    }

    private static final ConcurrentHashMap<String, Entry> OTHERS = new ConcurrentHashMap<String, Entry>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();

    /**
     * 이 플레이어에게 그릴 망토. 그림이 준비 안 됐거나 망토가 없으면 null.
     * 렌더링 중에 자주 불리므로 가볍게: 모르는 사람이면 조회만 예약합니다.
     *
     * @param local 내 캐릭터인지 (내 캐릭터는 서버를 거치지 않고 바로 반영)
     */
    public static Cape forPlayer(UUID uuid, String name, boolean local) {
        if (!ready || uuid == null) return null;
        Cape c;
        if (local) {
            c = selected();
        } else {
            if (!showOthers()) return null;
            String id = lookupId(uuid, name);
            if (id == null) return null;
            Entry e = OTHERS.get(id);
            if (e == null || System.currentTimeMillis() - e.at > LOOKUP_TTL) {
                if (PENDING.add(id)) scheduleLookup();
            }
            c = e == null ? null : Cape.byKey(e.key);
        }
        return c != null && texture(c) ? c : null;
    }

    /** 정품 UUID(버전 4)는 UUID로, 오프라인 서버 UUID(버전 3)는 이름으로 찾기. NPC 등은 건너뜀 */
    private static String lookupId(UUID uuid, String name) {
        int v = uuid.version();
        if (v == 4) return "u:" + uuid.toString().replace("-", "");
        if (v == 3 && name != null && name.matches("[A-Za-z0-9_]{1,16}")) return "n:" + name.toLowerCase(Locale.ROOT);
        return null;
    }

    private static synchronized void scheduleLookup() {
        if (pendingLookup != null && !pendingLookup.isDone()) return;
        pendingLookup = worker.schedule(new Runnable() {
            public void run() { lookupNow(); }
        }, 800, TimeUnit.MILLISECONDS);
    }

    private static void lookupNow() {
        List<String> ids = new ArrayList<String>();
        for (Iterator<String> it = PENDING.iterator(); it.hasNext() && ids.size() < 100; ) {
            ids.add(it.next());
            it.remove();
        }
        if (ids.isEmpty()) return;
        StringBuilder uuids = new StringBuilder(), names = new StringBuilder();
        for (String id : ids) {
            StringBuilder sb = id.startsWith("u:") ? uuids : names;
            if (sb.length() > 0) sb.append(',');
            sb.append('"').append(id.substring(2)).append('"');
        }
        String body = "{\"uuids\":[" + uuids + "],\"names\":[" + names + "]}";
        long now = System.currentTimeMillis();
        try {
            String res = new String(http("POST", server() + "/v1/lookup", body), UTF8);
            int split = res.indexOf("\"names\"");
            String uPart = split < 0 ? res : res.substring(0, split);
            String nPart = split < 0 ? "" : res.substring(split);
            for (String id : ids) OTHERS.put(id, new Entry("", now));
            Matcher m = UUID_HASH.matcher(uPart);
            while (m.find()) OTHERS.put("u:" + m.group(1), new Entry(m.group(2), now));
            m = NAME_HASH.matcher(nPart);
            while (m.find()) OTHERS.put("n:" + m.group(1), new Entry(m.group(2), now));
        } catch (Exception e) {
            // 서버에 못 닿으면 1분 뒤 다시
            for (String id : ids) OTHERS.put(id, new Entry("", now - LOOKUP_TTL + RETRY_AFTER_FAIL));
            log("망토 공유 서버 조회 실패: " + e, null);
        }
        if (!PENDING.isEmpty()) scheduleLookup();
    }

    /* ======================================================================
     * 내 망토를 공유 서버에 올리기 (정품 인증)
     * ====================================================================== */

    private static synchronized void scheduleSync(long delayMs) {
        if (pendingSync != null) pendingSync.cancel(false);
        pendingSync = worker.schedule(new Runnable() {
            public void run() { syncNow(); }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    private static void syncNow() {
        String uuid = platform.userUuid();
        String name = platform.userName();
        Cape cape = selected();
        String want = uuid + ":" + (cape == null ? "" : cape.key);
        String synced = P.getProperty("synced");
        // 오프라인 계정(UUID 버전 3)은 정품 인증을 못 하므로 서버에 올리지 않음
        if (uuid != null && uuid.length() == 32 && uuid.charAt(12) == '3') {
            status = cape == null ? "" : "오프라인 계정이라 망토는 내 화면에만 보여요";
            return;
        }
        // 고른 적도, 올린 적도 없으면 할 일 없음
        if (want.equals(synced) || (cape == null && (synced == null || !synced.startsWith(uuid + ":")))) {
            status = cape == null ? "" : "다른 모든 망토·다문 클라이언트 사용자에게도 보여요";
            return;
        }
        if (name == null || !name.matches("[A-Za-z0-9_]{1,16}")) {
            status = "계정 이름을 알 수 없어 다른 사람에게는 보이지 않아요";
            return;
        }
        status = "다른 사람에게 보이도록 올리는 중…";
        try {
            String serverId = randomHex(20);
            platform.joinServer(serverId);
            String body = "{\"name\":\"" + name + "\",\"serverId\":\"" + serverId + "\",\"cape\":"
                    + (cape == null ? "null" : "\"" + cape.key + "\"") + "}";
            http("POST", server() + "/v1/select", body);
            P.setProperty("synced", want);
            saveConfig();
            status = cape == null ? "" : "다른 모든 망토·다문 클라이언트 사용자에게도 보여요";
            log("망토 공유 서버에 올림: " + (cape == null ? "없음" : cape.english), null);
        } catch (HttpError e) {
            status = e.code == 403 ? "정품 확인에 실패해서 다른 사람에게는 보이지 않아요" : "공유 서버 오류 (" + e.code + "), 나에게만 보여요";
            log("망토 공유 실패: HTTP " + e.code, null);
        } catch (Exception e) {
            status = "정품 로그인이 아니라서 다른 사람에게는 보이지 않아요 (나에게는 보여요)";
            log("망토 공유 실패 (정품 인증): " + e, null);
        }
    }

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xFF));
        return sb.toString();
    }

    /* ======================================================================
     * HTTP
     * ====================================================================== */

    static final class HttpError extends Exception {
        final int code;
        HttpError(int code) { super("HTTP " + code); this.code = code; }
    }

    private static byte[] http(String method, String url, String jsonBody) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "AllCapes/" + VERSION);
        if (jsonBody != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream o = c.getOutputStream();
            try { o.write(jsonBody.getBytes(UTF8)); } finally { o.close(); }
        }
        int code = c.getResponseCode();
        if (code / 100 != 2) {
            c.disconnect();
            throw new HttpError(code);
        }
        return readAll(c.getInputStream());
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 4 * 1024 * 1024) throw new IllegalStateException("너무 큼");
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
