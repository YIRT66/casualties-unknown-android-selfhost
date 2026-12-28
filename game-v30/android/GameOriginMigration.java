package com.casualtiesport.selfhost;

import java.net.URI;

final class GameOriginMigration {
    private GameOriginMigration() {}

    static boolean isPreviousDefault(URI origin) {
        return "https".equalsIgnoreCase(origin.getScheme())
                && ("watched-brunette-dictionary-incomplete.trycloudflare.com".equalsIgnoreCase(origin.getHost())
                    || "game.tyxowo.top".equalsIgnoreCase(origin.getHost())
                    || "universal-api-production-fde6f480.up.railway.app".equalsIgnoreCase(origin.getHost()))
                && origin.getRawUserInfo() == null && origin.getRawQuery() == null && origin.getRawFragment() == null
                && ("".equals(origin.getRawPath()) || "/".equals(origin.getRawPath()))
                && (origin.getPort() == -1 || origin.getPort() == 443);
    }
}
