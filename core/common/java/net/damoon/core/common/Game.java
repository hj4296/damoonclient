package net.damoon.core.common;

import java.util.List;

/** 버전마다 다른 게임 정보 (HUD·전투 기록에서 씀) */
public interface Game {
    int KEY_FORWARD = 0, KEY_LEFT = 1, KEY_BACK = 2, KEY_RIGHT = 3, KEY_JUMP = 4,
            KEY_ATTACK = 5, KEY_USE = 6, KEY_SNEAK = 7, KEY_SPRINT = 8;

    /** 월드에 들어가 있는지 */
    boolean inWorld();

    /** 지금 다른 화면(메뉴·채팅 등)이 열려 있는지 */
    boolean screenOpen();

    /** F3 화면이 켜져 있는지 */
    boolean debugOpen();

    /** 1인칭인지 */
    boolean firstPerson();

    int fps();

    int ping();

    double x();

    double y();

    double z();

    /** 마인크래프트 방식 각도: 0 = 남(+Z), 90 = 서, 180 = 북, 270 = 동 */
    float yaw();

    /** 접속한 서버 주소 (싱글플레이면 null) */
    String server();

    String playerName();

    boolean keyDown(int key);

    /** 짧은 키 이름 (W, A, LMB 등). 길면 null */
    String keyName(int key);

    /** 머리·몸·다리·발 순서. 없으면 null */
    Object[] armor();

    /** {남은 내구도, 최대} 또는 null */
    int[] durability(Object stack);

    /** {이름, 남은 시간} */
    List<String[]> effects();

    /** 내 플레이어 (월드 밖이면 null) */
    Object self();

    String name(Object entity);

    float health(Object entity);

    float maxHealth(Object entity);

    /** 맞은 뒤 빨갛게 되는 시간 (10 → 0) */
    int hurtTime(Object entity);

    boolean alive(Object entity);
}
