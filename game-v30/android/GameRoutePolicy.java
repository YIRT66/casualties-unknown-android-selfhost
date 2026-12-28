package com.casualtiesport.selfhost;

/** 两个固定 HTTPS 入口共用一台主服。自建服和 UDP 地址始终由玩家控制。 */
final class GameRoutePolicy {
    static final String DIRECT = "https://game.tyxowo.top";
    static final String WEBSITE_HOST = "furuwu.xyz";
    static final String WEBSITE = "https://" + WEBSITE_HOST;
    static final String KEY = "cu_selected_game_route";

    enum Result { READY, UNREACHABLE, REFUSED }
    interface Probe { Result check(String server, boolean lobby); }

    static String other(String address) {
        if (DIRECT.equals(address)) return WEBSITE;
        if (WEBSITE.equals(address)) return DIRECT;
        return null;
    }

    static String active(String configured, String saved) {
        return other(configured) != null && other(saved) != null ? saved : configured;
    }

    static boolean transientStatus(String server, int status) {
        // 网站更新时如果撤下了游戏路由，允许恢复直连。禁止借换线重试账号拒绝或限流。
        return (status == 404 && WEBSITE.equals(server))
                || status == 408 || status == 502 || status == 503 || status == 504
                || status >= 520 && status <= 524 || status == 530;
    }

    static String replacement(String current, boolean startup, Probe probe) {
        String target = other(current);
        if (target == null) return null;
        // 入口被主服主动关闭、限流或拒绝时保留原状态。单次网络抖动也不切换。
        if (startup && probe.check(current, true) != Result.UNREACHABLE) return null;
        if (probe.check(target, false) != Result.READY || probe.check(target, true) != Result.READY) return null;
        if (startup && probe.check(current, true) != Result.UNREACHABLE) return null;
        return target;
    }

    static boolean validGateway(String server, String upstream) {
        return !WEBSITE.equals(server) || "game.tyxowo.top".equals(upstream);
    }

    private GameRoutePolicy() {}
}
