package com.glory.launcher.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.PixelCopy;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.glory.Config;
import com.glory.launcher.Preferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import es.dmoral.toasty.Toasty;

/**
 * v1.22 (ideias L1, L2, L3 e L5 do Dono):
 *  L1 modo bateria/FPS adaptativo (teto de FPS no settings.ini);
 *  L2 print da tela do launcher + compartilhar com 1 toque;
 *  L3 limpar espaco (so cache/temporarios do proprio launcher);
 *  L5 backup das configuracoes em JSON (sem senha, sem conta).
 * Nada aqui apaga dados do jogo (OBB/texdb/SAMP), conta ou o patch
 * de veiculos CG/Gol.
 */
public final class LauncherExtras {

    private LauncherExtras() {}

    // ---------------------------------------------------------------- L1

    /** FPS escolhido pelo jogador nas configuracoes (30/60/90/120). */
    public static int selectedFps(Context ctx) {
        try {
            int fps = Integer.parseInt(Preferences.getString(ctx, Preferences.FPS_LIMIT, "60"));
            if (fps == 30 || fps == 60 || fps == 90 || fps == 120) return fps;
        } catch (Exception ignored) {}
        return 60;
    }

    /** Nivel de bateria 0-100, ou -1 se nao der para ler. */
    public static int batteryPercent(Context ctx) {
        try {
            Intent intent = ctx.registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent == null) return -1;
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level < 0 || scale <= 0) return -1;
            return Math.round(level * 100f / scale);
        } catch (Exception ignored) {
            return -1;
        }
    }

    public static boolean isCharging(Context ctx) {
        try {
            Intent intent = ctx.registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent == null) return false;
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            return status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static boolean isPowerSaveMode(Context ctx) {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isPowerSaveMode();
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Teto de FPS que vale agora. Modo bateria desligado = FPS escolhido
     * (comportamento de sempre). Ligado: economia de energia do Android
     * ou bateria <= 20% (sem carregar) = 30 FPS; bateria <= 40% (sem
     * carregar) = no maximo 60 FPS; carregando ou bateria boa = escolhido.
     */
    public static int effectiveFps(Context ctx) {
        int chosen = selectedFps(ctx);
        if (!Preferences.getBoolean(ctx, Preferences.BATTERY_SAVER_MODE, false)) {
            return chosen;
        }
        if (isPowerSaveMode(ctx)) return Math.min(chosen, 30);
        if (!isCharging(ctx)) {
            int pct = batteryPercent(ctx);
            if (pct >= 0 && pct <= 20) return Math.min(chosen, 30);
            if (pct >= 0 && pct <= 40) return Math.min(chosen, 60);
        }
        return chosen;
    }

    /** Texto curto do estado do modo bateria para a tela de configuracoes. */
    public static String batteryStatusText(Context ctx) {
        boolean on = Preferences.getBoolean(ctx, Preferences.BATTERY_SAVER_MODE, false);
        int pct = batteryPercent(ctx);
        String battery = pct >= 0 ? ("Bateria " + pct + "%" + (isCharging(ctx) ? " (carregando)" : "")) : "Bateria --";
        if (!on) {
            return battery + " • Modo bateria desligado: vale o FPS escolhido ("
                    + selectedFps(ctx) + " FPS).";
        }
        String why = "";
        if (isPowerSaveMode(ctx)) why = " (economia de energia do Android ligada)";
        else if (!isCharging(ctx) && pct >= 0 && pct <= 40) why = " (bateria baixa)";
        return battery + " • Modo bateria ligado: teto agora de "
                + effectiveFps(ctx) + " FPS" + why + ".";
    }

    /**
     * Grava o teto de FPS no SAMP/settings.ini (mesma chave FPSLimit que
     * o nativo le em settings.cpp). So mexe nessa linha; se o ini ainda
     * nao existe (dados nao baixados), nao cria nada.
     */
    public static void applyFpsCap(Context ctx) {
        try {
            int fps = effectiveFps(ctx);
            File ini = new File(Config.GAME_PATH + "SAMP/settings.ini");
            if (!ini.exists()) {
                File ext = ctx.getExternalFilesDir(null);
                if (ext != null) {
                    File alt = new File(ext, "SAMP/settings.ini");
                    if (alt.exists()) ini = alt;
                }
            }
            if (!ini.exists()) return;

            List<String> lines = new ArrayList<>();
            boolean found = false;
            try (BufferedReader reader = new BufferedReader(new FileReader(ini))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.trim().startsWith("FPSLimit=")) {
                        lines.add("FPSLimit=" + fps);
                        found = true;
                    } else {
                        lines.add(line);
                    }
                }
            }
            if (!found) {
                int guiIndex = -1;
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).trim().equalsIgnoreCase("[gui]")) { guiIndex = i; break; }
                }
                if (guiIndex >= 0) lines.add(guiIndex + 1, "FPSLimit=" + fps);
                else { lines.add("[gui]"); lines.add("FPSLimit=" + fps); }
            }
            try (FileWriter writer = new FileWriter(ini, false)) {
                for (String l : lines) writer.write(l + "\n");
            }
        } catch (Exception ignored) {
            // Falha aqui nunca trava o launcher nem o JOGAR.
        }
    }

    // ---------------------------------------------------------------- L2

    /**
     * Print da tela atual do LAUNCHER (PixelCopy da janela, sem pedir
     * permissao de gravacao de tela) e abre o compartilhar do Android.
     * Dentro do jogo nao ha superficie capturavel sem MediaProjection,
     * entao o botao fica na tela inicial (limite honesto).
     */
    public static void captureAndShareScreenshot(final Activity activity) {
        try {
            android.view.View decor = activity.getWindow().getDecorView();
            int width = decor.getWidth();
            int height = decor.getHeight();
            if (width <= 0 || height <= 0) {
                Toasty.error(activity, "Não consegui tirar a foto da tela agora", Toast.LENGTH_SHORT).show();
                return;
            }
            final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            PixelCopy.request(activity.getWindow(), bitmap, result -> {
                if (result != PixelCopy.SUCCESS) {
                    Toasty.error(activity, "Não consegui tirar a foto da tela agora", Toast.LENGTH_SHORT).show();
                    return;
                }
                shareScreenshotBitmap(activity, bitmap);
            }, new Handler(Looper.getMainLooper()));
        } catch (Exception e) {
            Toasty.error(activity, "Não consegui tirar a foto da tela agora", Toast.LENGTH_SHORT).show();
        }
    }

    private static void shareScreenshotBitmap(final Activity activity, final Bitmap bitmap) {
        new Thread(() -> {
            try {
                File dir = new File(activity.getCacheDir(), "prints");
                if (!dir.exists()) dir.mkdirs();
                File file = new File(dir, "nexus-print-" + System.currentTimeMillis() + ".png");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                Uri uri = FileProvider.getUriForFile(activity,
                        activity.getPackageName() + ".fileprovider", file);
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("image/png");
                share.putExtra(Intent.EXTRA_STREAM, uri);
                share.putExtra(Intent.EXTRA_TEXT, "Nexus RP — GTA San Andreas online, roleplay brasileiro no celular");
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                activity.runOnUiThread(() -> {
                    try {
                        activity.startActivity(Intent.createChooser(share, "Compartilhar foto da tela"));
                    } catch (Exception e) {
                        Toasty.error(activity, "Nenhum aplicativo para compartilhar a foto", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() ->
                        Toasty.error(activity, "Não consegui salvar a foto da tela", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    // ---------------------------------------------------------------- L3

    /**
     * Limpar espaco com 1 toque. Apaga SOMENTE:
     *  1) conteudo de getCacheDir() (cache interno do launcher, inclui
     *     a pasta prints/ dos prints compartilhados);
     *  2) conteudo de getExternalCacheDir()/getExternalCacheDirs()
     *     (cache externo do proprio app);
     *  3) arquivos .part, .tmp, .progress e .parts-layout dentro de
     *     <pasta do jogo>/.nexus_tmp (temporarios de download parcial;
     *     apagar faz um download interrompido recomecar do zero).
     * NUNCA apaga: dados do jogo (anim/audio/data/models/texdb/SAMP,
     * OBB), settings.ini, conta/nickname, configuracoes nem o patch
     * de veiculos CG/Gol (texdb/gta3.img + marcador). Retorna os bytes
     * liberados.
     */
    public static long cleanLauncherCache(Context ctx) {
        long freed = 0;
        freed += deleteContents(ctx.getCacheDir());
        try {
            freed += deleteContents(ctx.getExternalCacheDir());
        } catch (Exception ignored) {}
        try {
            File[] extCaches = ctx.getExternalCacheDirs();
            if (extCaches != null) {
                for (File dir : extCaches) freed += deleteContents(dir);
            }
        } catch (Exception ignored) {}
        try {
            File tmpDir = new File(Config.GAME_PATH + ".nexus_tmp");
            File[] files = tmpDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    String name = f.getName().toLowerCase(Locale.US);
                    if (f.isFile() && (name.endsWith(".part") || name.endsWith(".tmp")
                            || name.endsWith(".progress") || name.endsWith(".parts-layout"))) {
                        long len = f.length();
                        if (f.delete()) freed += len;
                    }
                }
            }
        } catch (Exception ignored) {}
        return freed;
    }

    private static long deleteContents(File dir) {
        if (dir == null || !dir.exists()) return 0;
        long freed = 0;
        File[] children = dir.listFiles();
        if (children == null) return 0;
        for (File child : children) freed += deleteRecursive(child);
        return freed;
    }

    private static long deleteRecursive(File file) {
        long freed = 0;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) freed += deleteRecursive(child);
            }
        }
        long len = file.isFile() ? file.length() : 0;
        if (file.delete()) freed += len;
        return freed;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.getDefault(), "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.getDefault(), "%.1f MB", mb);
        return String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0);
    }

    // ---------------------------------------------------------------- L5

    /** Chaves que entram no backup. Sem nickname, sem IP, sem senha. */
    private static final String[] BACKUP_STRING_KEYS = {
            Preferences.HUD_TYPE, Preferences.FPS_LIMIT,
            Preferences.CHAT_FONT_SIZE, Preferences.CHAT_WIDTH_PERCENT,
            Preferences.CHAT_LINES_COUNT
    };
    private static final String[] BACKUP_BOOLEAN_KEYS = {
            Preferences.FPS_COUNTER, Preferences.FAST_CONNECT,
            Preferences.WIFI_ONLY_DOWNLOAD, Preferences.BATTERY_SAVER_MODE
    };
    private static final String[] BACKUP_INT_KEYS = {
            Preferences.BUTTON_SIZE_PERCENT, Preferences.BUTTON_OPACITY_PERCENT
    };

    public static String buildSettingsBackupJson(Context ctx) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "nexus-rp-launcher");
        root.put("tipo", "backup-configuracoes");
        root.put("versaoBackup", 1);
        JSONObject prefs = new JSONObject();
        for (String key : BACKUP_STRING_KEYS) {
            if (Preferences.existKey(ctx, key)) prefs.put(key, Preferences.getString(ctx, key));
        }
        for (String key : BACKUP_BOOLEAN_KEYS) {
            if (Preferences.existKey(ctx, key)) prefs.put(key, Preferences.getBoolean(ctx, key));
        }
        for (String key : BACKUP_INT_KEYS) {
            if (Preferences.existKey(ctx, key)) prefs.put(key, Preferences.getInt(ctx, key, 100));
        }
        root.put("configuracoes", prefs);
        return root.toString(2);
    }

    public static void writeBackupToUri(Context ctx, Uri uri) throws Exception {
        String json = buildSettingsBackupJson(ctx);
        try (OutputStream out = ctx.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("sem saida");
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Importa o backup: valida o arquivo, so aceita as chaves conhecidas
     * e corrige valores fora do limite. Nao toca em dados do jogo, conta
     * nem senha. Retorna quantas configuracoes foram aplicadas.
     */
    public static int importSettingsBackup(Context ctx, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("sem entrada");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            int total = 0;
            while ((line = reader.readLine()) != null) {
                total += line.length();
                if (total > 262144) throw new IllegalArgumentException("arquivo grande demais");
                sb.append(line).append('\n');
            }
        }
        JSONObject root = new JSONObject(sb.toString());
        if (!"nexus-rp-launcher".equals(root.optString("app"))
                || !"backup-configuracoes".equals(root.optString("tipo"))) {
            throw new IllegalArgumentException("arquivo nao e backup do Nexus");
        }
        JSONObject prefs = root.optJSONObject("configuracoes");
        if (prefs == null) throw new IllegalArgumentException("backup sem configuracoes");

        int applied = 0;
        for (String key : BACKUP_STRING_KEYS) {
            if (!prefs.has(key)) continue;
            String value = prefs.optString(key, "");
            if (Preferences.HUD_TYPE.equals(key)) {
                value = "classic".equalsIgnoreCase(value) ? "classic" : "nexus";
            } else if (Preferences.FPS_LIMIT.equals(key)) {
                if (!("30".equals(value) || "60".equals(value)
                        || "90".equals(value) || "120".equals(value))) value = "60";
            } else if (Preferences.CHAT_FONT_SIZE.equals(key)) {
                value = String.valueOf(clamp(parseInt(value, 20), 14, 36));
            } else if (Preferences.CHAT_WIDTH_PERCENT.equals(key)) {
                value = String.valueOf(clamp(parseInt(value, 45), 30, 70));
            } else if (Preferences.CHAT_LINES_COUNT.equals(key)) {
                value = String.valueOf(clamp(parseInt(value, 7), 4, 15));
            }
            Preferences.putString(ctx, key, value);
            applied++;
        }
        for (String key : BACKUP_BOOLEAN_KEYS) {
            if (!prefs.has(key)) continue;
            Preferences.putBoolean(ctx, key, prefs.optBoolean(key, false));
            applied++;
        }
        for (String key : BACKUP_INT_KEYS) {
            if (!prefs.has(key)) continue;
            int value = prefs.optInt(key, 100);
            if (Preferences.BUTTON_SIZE_PERCENT.equals(key)) value = clamp(value, 70, 130);
            if (Preferences.BUTTON_OPACITY_PERCENT.equals(key)) value = clamp(value, 30, 100);
            Preferences.putInt(ctx, key, value);
            applied++;
        }
        if (applied == 0) throw new IllegalArgumentException("backup vazio");
        applyFpsCap(ctx);
        return applied;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Math.round(Float.parseFloat(value));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
