package com.glory;

import static com.glory.Config.APP_PATH;
import static com.glory.Config.GAME_PATH;

import android.app.Activity;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Scanner;

import es.dmoral.toasty.Toasty;
import org.ini4j.Wini;
import android.content.Intent;
import com.glory.launcher.activities.DataDownloadActivity;
import com.glory.launcher.activities.ChooseServerActivity;

public class Utils extends AppCompatActivity {

    protected void onCreate(Bundle bundle) { super.onCreate(bundle); }

    static boolean downloading = false;
    static Integer typeInstall = 0;
    public static Integer INSTALL_TYPE_CLIENT = 1;
    public static Integer INSTALL_TYPE_REINSTALL = 2;
    public static Integer INSTALL_TYPE_UPDATE_GAMEFILES = 3;
    public static Integer INSTALL_TYPE_GRAPHICS = 4;

    // 1 - reinstall the game (only files)
    // 2 - graph (gta_sa.set)
    public static void handleServerPlay(
            Context context,
            Activity activity,
            int serverId
    ) {
        if (!Utils.isGameInstalled()) {
            // Ciclo3: nunca retorno mudo no JOGAR.
            showMessage("Dados do jogo não encontrados no celular. "
                    + "Baixe os dados na tela inicial e tente de novo.", context);
            return;
        }

        File gameFiles = new File(Config.GAME_PATH + "data/ver.ini");
        int TARGET_GAMEFILES_VERSION = 0;

        if (gameFiles.exists()) {
            try {
                Wini w = new Wini(gameFiles);
                TARGET_GAMEFILES_VERSION = Integer.parseInt(
                        w.get("versions", "gameFilesVersion")
                );
            } catch (Exception e) {
                Utils.writeLog(context, 'e', e.getMessage());
            }
        }

        if (App.getInstance().targetGameFilesVersion != null
                && App.getInstance().targetGameFilesVersion != TARGET_GAMEFILES_VERSION) {
            App.getInstance().downloadID = App.INSTALL_TYPE_UPDATE_GAMEFILES;
            context.startActivity(new Intent(context, DataDownloadActivity.class)); // B8: fluxo atual
            activity.finish();
            return;
        }

        File settings = new File(Config.GAME_PATH + "SAMP/settings.ini");
        if (!settings.exists() || settings.length() == 0) {
            prepareSampDir(Config.GAME_PATH);
        }
        if (!settings.exists() || settings.length() == 0) {
            showMessage("Não deu para criar o arquivo de configurações. "
                    + "Confira a permissão de acesso a todos os arquivos "
                    + "e o espaço livre, e toque em JOGAR de novo.", context);
            return;
        }
        // Ciclo3: settings.ini corrompido nao e mais JOGAR mudo. Se o
        // Wini nao conseguir ler, guarda o arquivo antigo como
        // settings.ini.corrompido-<timestamp> (nao apaga: pode ter a
        // senha do jogador — nao compartilhar), recria os padroes com
        // prepareSampDir (nick das Preferences + buttonscale/opacity
        // salvos, sem mudar valores de botao) e avisa em PT. So uma
        // tentativa de recriar; se falhar, avisa e para.
        Wini w = null;
        for (int attempt = 0; attempt < 2 && w == null; attempt++) {
            try {
                w = new Wini(settings);
            } catch (IOException | RuntimeException e) {
                Utils.writeLog(context, 'e', String.valueOf(e.getMessage()));
                if (attempt == 1) break;
                File backup = new File(settings.getParentFile(),
                        "settings.ini.corrompido-" + System.currentTimeMillis());
                if (!settings.renameTo(backup)) break;
                prepareSampDir(Config.GAME_PATH);
                if (!settings.exists() || settings.length() == 0) break;
                showMessage("O arquivo de configurações estava corrompido "
                        + "e foi recriado no padrão. Confira seu nome de usuário.", context);
            }
        }
        if (w == null) {
            showMessage("Não deu para ler nem recriar o arquivo de configurações. "
                    + "Confira a permissão de acesso a todos os arquivos "
                    + "e o espaço livre, e toque em JOGAR de novo.", context);
            return;
        }
        try {
            w.put("client", "server", serverId);
            // Nexus RP: grava também o host e a porta do servidor escolhido
            // Ciclo4: se o servidor nao for achado na lista, grava o
            // Nexus oficial em vez de deixar host/porta velhos no ini
            // (conectaria no servidor errado sem avisar).
            String host = com.glory.launcher.network.Links.SERVER_IP;
            int port = com.glory.launcher.network.Links.SERVER_PORT;
            try {
                for (com.glory.launcher.network.Server s : App.getInstance().getServerList()) {
                    if (s.getID() != null && s.getID() == serverId
                            && s.getIP() != null && !s.getIP().isEmpty()) {
                        host = s.getIP();
                        port = s.getPort();
                        break;
                    }
                }
            } catch (Exception ignored) {}
            w.put("client", "host", host);
            w.put("client", "port", String.valueOf(port));
            String nick = com.glory.launcher.util.NicknameHelper.getNickname(context);
            if (nick != null && !nick.isEmpty()) {
                w.put("client", "name", nick);
            }
            w.store();

            if (activity instanceof com.glory.launcher.activities.ChooseServerActivity) {
                Intent gameIntent = new Intent(context, com.glory.game.SAMP.class);
                context.startActivity(gameIntent);
                activity.finish();
            } else {
                context.startActivity(
                        new Intent(context, com.glory.launcher.activities.ChooseServerActivity.class)
                );
                activity.finish();
            }

        } catch (IOException | RuntimeException e) {
            // Falha ao GRAVAR (permissao/disco): nao renomeia ini bom,
            // so avisa em PT em vez de JOGAR mudo.
            Utils.writeLog(context, 'e', String.valueOf(e.getMessage()));
            showMessage("Não deu para gravar as configurações. "
                    + "Confira a permissão de acesso a todos os arquivos "
                    + "e o espaço livre, e toque em JOGAR de novo.", context);
        }
    }


    public static boolean getDownloading() { return downloading; }
    public static Integer getInstallType () { return typeInstall; }
    public static boolean setDownloading(boolean value) { return downloading = value; }
    public static Integer setInstallType(int type) { return typeInstall = type; }

    public static void writeLog(Activity activity, char type, String message) {
        // Ciclo4: delega p/ o overload Context, que protege contra
        // getExternalFilesDir null (NPE fora do try fechava o app).
        if (activity != null) writeLog((Context) activity, type, message);
    }
    public static void writeLog(Context context, char type, String message) {
        if (context == null) return;
        if (message == null) message = "";
        try {
            java.io.File extDir = context.getExternalFilesDir((String) null);
            if (extDir == null) return;
            File logFile = new File(extDir.getPath() + "/logs.txt");
            Date dateNow = new Date();
            SimpleDateFormat formatForDateNow = new SimpleDateFormat("dd.MM.yyyy hh:mm:ss", Locale.ENGLISH);
            if (logFile.exists()) {
                Writer output = new BufferedWriter(new FileWriter(logFile, true));
                if (type == 'e') {
                    output.write("\nERROR: ");
                } else if (type == 'i') {
                    output.write("\nINFO: ");
                } else if (type == 'w') {
                    output.write("\nWARNING: ");
                }
                output.write(formatForDateNow.format(dateNow) + " - " + message);
                output.flush();
                output.close();
            } else if (logFile.createNewFile()) {
                Writer output2 = new BufferedWriter(new FileWriter(logFile, false));
                if (type == 'e') {
                    output2.write("ERROR: ");
                } else if (type == 'i') {
                    output2.write("INFO: ");
                } else if (type == 'w') {
                    output2.write("WARNING: ");
                }
                output2.write(formatForDateNow.format(dateNow) + " - " + message);
                output2.flush();
                output2.close();
            }
        } catch (Exception e) {
            Log.e("LOG", e.toString());
        }
    }
    public static String convertStreamToString(InputStream is) {
        Scanner s = new Scanner(is).useDelimiter("\\A");
        return s.hasNext() ? s.next().replace(",", ",\n") : "";
    }
    public static String formatFileSize(long size) {
        String hrSize = null;

        double b = size;
        double k = size/1024.0;
        double m = ((size/1024.0)/1024.0);
        double g = (((size/1024.0)/1024.0)/1024.0);
        double t = ((((size/1024.0)/1024.0)/1024.0)/1024.0);

        DecimalFormat dec = new DecimalFormat("0.00", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US));

        if ( t>1 ) {
            hrSize = dec.format(t).concat(" TB");
        } else if ( g>1 ) {
            hrSize = dec.format(g).concat(" GB");
        } else if ( m>1 ) {
            hrSize = dec.format(m).concat(" MB");
        } else if ( k>1 ) {
            hrSize = dec.format(k).concat(" KB");
        } else {
            hrSize = dec.format(b).concat(" B");
        }
        return hrSize;
    }
    public static void showMessage(String _s, Context context) {
        Toasty.info(context, _s, Toast.LENGTH_LONG).show(); }

    public static boolean isInternetConnected(Context context)
    {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo netInfo = cm.getActiveNetworkInfo();
        if (netInfo != null && netInfo.isConnectedOrConnecting()) { return true; }
        return false;
    }

    public static boolean hasStoragePermission(Context context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            return android.os.Environment.isExternalStorageManager();
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            return androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /** v1.17: so considera instalado com os arquivos-sentinela completos
     *  (os mesmos da MainActivity). Antes bastavam anim/data/models
     *  existirem: pasta parcial era dada como instalada e o jogo fechava,
     *  ou uma parcial vencia dados completos em outro caminho. */
    public static boolean checkGameInPath(String path) {
        if (path == null || path.isEmpty()) return false;
        if (!path.endsWith("/")) path += "/";
        return fileAtLeast(new File(path + "anim/ped.ifp"), 1000000L)
                && fileAtLeast(new File(path + "models/effects.fxp"), 500000L)
                && fileAtLeast(new File(path + "data/gta.dat"), 1000L)
                && fileAtLeast(new File(path + "texdb/gta3.img"), 100000000L);
    }

    private static boolean fileAtLeast(File f, long minBytes) {
        return f != null && f.isFile() && f.length() >= minBytes;
    }

    public static boolean isGameInstalled() {
        String extRoot = "";
        try {
            extRoot = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
        } catch (Exception ignored) {}

        // Ordem de preferencia entre pastas COMPLETAS (checkGameInPath ja
        // exige sentinelas): NexusMobile primeiro, depois legados/outros
        // launchers. Pasta parcial nunca e escolhida aqui.
        String[] candidates = new String[] {
            Config.GAME_PATH,
            "/storage/emulated/0/NexusMobile/",
            "/storage/emulated/0/NexusMobile/files/",
            extRoot.isEmpty() ? "" : extRoot + "/NexusMobile/",
            extRoot.isEmpty() ? "" : extRoot + "/NexusMobile/files/",
            "/sdcard/NexusMobile/",
            "/sdcard/NexusMobile/files/",
            "/storage/emulated/0/GTA/",
            "/storage/emulated/0/GTA/files/",
            "/storage/emulated/0/GTASA/",
            "/storage/emulated/0/GTASA/files/",
            "/storage/emulated/0/GTA SA/",
            "/storage/emulated/0/GTA SA/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.nexus.launcher/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.glory.game/files/",
            "/storage/emulated/0/Android/data/com.glory.game/files/",
            "/storage/emulated/0/Android/data/com.sampunity.game/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.sampunity.game/files/",
            "/storage/emulated/0/Android/data/com.rockstargames.gtasa/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.rockstargames.gtasa/files/",
            "/storage/emulated/0/SAMP/",
            "/storage/emulated/0/SAMP/files/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/files/"
        };

        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String candidate : candidates) {
            if (candidate == null || candidate.isEmpty()) continue;
            if (!candidate.endsWith("/")) candidate += "/";
            if (!seen.add(candidate)) continue;
            if (checkGameInPath(candidate)) {
                Config.setGamePath(candidate);
                prepareSampDir(candidate);
                return true;
            }
        }
        return false;
    }

    public static void prepareSampDir(String gamePath) {
        if (!gamePath.endsWith("/")) gamePath += "/";
        File sampDir = new File(gamePath + "SAMP");
        if (!sampDir.exists()) sampDir.mkdirs();
        File settings = new File(sampDir, "settings.ini");
        if (!settings.exists() || settings.length() == 0) {
            try {
                String nick = "Player";
                try {
                    nick = com.glory.launcher.Preferences.getString(com.glory.App.getInstance(), com.glory.launcher.Preferences.NICKNAME, "Player");
                } catch (Exception ignored) {}
                // Ciclo4: nick gravado cru no ini; quebra de linha/=/[]
                // corromperia o arquivo (ou injetaria host). Invalido
                // nasce "Player" e o JOGAR pede o nome certo.
                if (nick == null || !nick.trim().matches("[A-Za-z0-9]+(_[A-Za-z0-9]+)+")) {
                    nick = "Player";
                } else {
                    nick = nick.trim();
                }

                // v1.21: ini novo ja nasce com o ajuste de botoes salvo
                // nas configuracoes (se o jogador mexeu antes de baixar
                // os dados, o ajuste nao se perde).
                String buttonScale = "1.000000";
                String buttonOpacity = "1.000000";
                try {
                    int size = com.glory.launcher.Preferences.getInt(
                            com.glory.App.getInstance(),
                            com.glory.launcher.Preferences.BUTTON_SIZE_PERCENT, 100);
                    int opacity = com.glory.launcher.Preferences.getInt(
                            com.glory.App.getInstance(),
                            com.glory.launcher.Preferences.BUTTON_OPACITY_PERCENT, 100);
                    if (size < 70) size = 70;
                    if (size > 130) size = 130;
                    if (opacity < 30) opacity = 30;
                    if (opacity > 100) opacity = 100;
                    buttonScale = String.format(java.util.Locale.US, "%.6f", size / 100.0f);
                    buttonOpacity = String.format(java.util.Locale.US, "%.6f", opacity / 100.0f);
                } catch (Exception ignored) {}

                String iniContent = "[client]\n"
                        + "name=" + nick + "\n"
                        + "server=1\n"
                        + "host=179.198.105.167\n"
                        + "port=7711\n"
                        + "version=0.3.7\n"
                        + "password=\n"
                        + "autoaim=0\n\n"
                        + "[gui]\n"
                        + "Font=arial.ttf\n"
                        // B2: padrao alinhado com a tela de configuracoes
                        // (fonte 20pt, largura 45%, 7 linhas). Antes nascia
                        // 30pt/1150px, fora da faixa dos sliders.
                        + "FontSize=20.000000\n"
                        + "FontOutline=2\n"
                        + "ChatPosX=0.015000\n"
                        + "ChatPosY=0.025000\n"
                        + "ChatSizeX=0.450000\n"
                        + "ChatSizeY=0.000000\n"
                        + "chatlines=7\n"
                        // v1.21: tamanho/transparencia dos botoes
                        + "buttonscale=" + buttonScale + "\n"
                        + "buttonopacity=" + buttonOpacity + "\n"
                        + "fps=0\n"
                        + "hud_type=nexus\n"
                        + "ChatMaxMessages=250\n"
                        + "SpawnScreenPosX=660.000000\n"
                        + "SpawnScreenPosY=950.000000\n"
                        + "SpawnScreenSizeX=600.000000\n"
                        + "SpawnScreenSizeY=100.000000\n"
                        + "HealthBarWidth=100.000000\n"
                        + "HealthBarHeight=10.000000\n"
                        + "ScoreBoardSizeX=846.000000\n"
                        + "ScoreBoardSizeY=614.000000\n"
                        + "Dialog=1\n"
                        + "fpsinfo=0\n"
                        + "FPSLimit=60\n"
                        + "firstperson=1\n";

                java.io.FileWriter fw = new java.io.FileWriter(settings);
                fw.write(iniContent);
                fw.flush();
                fw.close();
            } catch (Exception ignored) {}
        }
    }

    public static String getDiagnosisInfo(Context context) {
        StringBuilder sb = new StringBuilder();
        boolean perm = hasStoragePermission(context);
        sb.append("Acesso ao armazenamento (Storage Permission): ").append(perm ? "Permitido (OK)" : "Negado (DENIED!)").append("\n\n");

        sb.append("Verificando pastas:\n");
        String[] checks = new String[] {
            "/storage/emulated/0/NexusMobile/",
            "/storage/emulated/0/NexusMobile/files/",
            "/storage/emulated/0/GTA/",
            "/storage/emulated/0/GTA/files/"
        };
        for (String p : checks) {
            File f = new File(p);
            sb.append("• ").append(p).append(" -> ");
            if (!f.exists()) {
                sb.append("não existe (not found)\n");
            } else {
                sb.append("A pasta existe. Conteúdo: ");
                String[] list = f.list();
                if (list == null) {
                    sb.append("sem acesso de leitura!\n");
                } else {
                    sb.append(java.util.Arrays.toString(list)).append("\n");
                }
            }
        }
        return sb.toString();
    }

    public static void writeLog(Exception e)
    {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        e.printStackTrace(pw);
        String text = sw.toString();
        writeFile(APP_PATH+"/log.txt", text);
    }

    public static void writeFile(String path, String str)
    {
        File file = new File(path);
        try { if (!file.exists()) file.createNewFile(); } catch (IOException e) { e.printStackTrace(); }
        FileWriter fileWriter = null;
        try {
            fileWriter = new FileWriter(new File(path), false);
            fileWriter.write(str);
            fileWriter.flush();
        } catch (IOException e) { e.printStackTrace(); } finally { try { if (fileWriter != null) fileWriter.close(); } catch (IOException e) { e.printStackTrace(); }}
    }
}


