package com.glory;

public class Config {
    public static String APP_PATH = "/storage/emulated/0/NexusMobile/";
    public static String PATH_DOWNLOADS = APP_PATH + "downloads/";
    public static String GAME_PATH = APP_PATH;
    // API antiga desativada — a lista de servidores é fixa no App.java
    public static final String API_LINK = "https://discord.gg/SDWMWJ7YEV/";

    public static final String VK_LINK = "https://discord.gg/SDWMWJ7YEV";
    public static final String YT_LINK = "https://discord.gg/SDWMWJ7YEV";
    public static final String DS_LINK = "https://discord.gg/SDWMWJ7YEV";

    public static void setGamePath(String path) {
        if (!path.endsWith("/")) {
            path = path + "/";
        }
        APP_PATH = path;
        GAME_PATH = path;
        PATH_DOWNLOADS = path + "downloads/";
    }
}
