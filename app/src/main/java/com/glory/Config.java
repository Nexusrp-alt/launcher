package com.glory;

public class Config {
    public static String APP_PATH = "/storage/emulated/0/NexusMobile/";
    public static String PATH_DOWNLOADS = APP_PATH + "downloads/";
    public static String GAME_PATH = APP_PATH;
    // B4: nao existe backend/API do Nexus. Noticias = changelog do
    // manifest.json (WhatsNewDialog); lista de servidores fixa no App.java.
    // O unico link social real e o convite do Discord.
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
