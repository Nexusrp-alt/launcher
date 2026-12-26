package com.glory.launcher.network;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.glory.game.BuildConfig;
import com.glory.launcher.network.model.LauncherManifest;
import com.google.gson.Gson;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ManifestManager {

    private static final String TAG = "ManifestManager";
    private static final String CACHE_FILE_NAME = "manifest_cache.json";
    private static final int TIMEOUT_MS = 8000;

    private static volatile ManifestManager instance;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Gson gson = new Gson();

    private LauncherManifest cachedManifest;

    public interface ManifestCallback {
        void onSuccess(LauncherManifest manifest);
        void onError(Exception exception, LauncherManifest fallbackManifest);
    }

    private ManifestManager() {
    }

    public static ManifestManager getInstance() {
        if (instance == null) {
            synchronized (ManifestManager.class) {
                if (instance == null) {
                    instance = new ManifestManager();
                }
            }
        }
        return instance;
    }

    public static String getUserAgent() {
        return "NexusLauncher/" + BuildConfig.VERSION_NAME;
    }

    public synchronized LauncherManifest getCachedManifest() {
        return cachedManifest;
    }

    // v1.28 ciclo2: schema sozinho nao prova nada (o modelo tem
    // schema=2 por padrao, entao "{}" passava). Manifest valido tem
    // dados com arquivos e versao do launcher.
    private static boolean isValid(LauncherManifest m) {
        if (m == null || m.getSchema() < 1
                || m.getData() == null
                || m.getData().getFiles() == null
                || m.getData().getFiles().isEmpty()
                || m.getLauncher() == null
                || m.getLauncher().getVersionCode() <= 0) {
            return false;
        }
        // Ciclo seguinte: sem baseUrl/apkUrl o manifest "valido"
        // quebrava o download e o aviso de atualizacao (toque sem
        // fazer nada). Nome de arquivo com pasta ("../") escreveria
        // fora da pasta temporaria: manifest assim nao entra, fica
        // o cache/embutido bom.
        String baseUrl = m.getData().getBaseUrl();
        String apkUrl = m.getLauncher().getApkUrl();
        if (baseUrl == null || baseUrl.trim().isEmpty()
                || apkUrl == null || apkUrl.trim().isEmpty()) {
            return false;
        }
        for (LauncherManifest.DataFile f : m.getData().getFiles()) {
            if (f == null || f.getName() == null || f.getName().trim().isEmpty()
                    || f.getName().contains("/") || f.getName().contains("\\")
                    || f.getName().contains("..")) {
                return false;
            }
        }
        return true;
    }

    // Ciclo seguinte: cache de versao velha nao vence o manifest
    // embutido novo. Quem atualizou o APK e esta sem rede ficava com
    // o manifest da versao anterior (changelog/dados velhos) ate a
    // busca na internet dar certo. Vale o maior versionCode; empate
    // fica o cache (pode ter dados mais novos com a mesma versao).
    private static LauncherManifest pickNewer(LauncherManifest cache,
                                              LauncherManifest embedded) {
        if (cache == null) return embedded;
        if (embedded == null) return cache;
        int cacheCode = cache.getLauncher() != null
                ? cache.getLauncher().getVersionCode() : 0;
        int embeddedCode = embedded.getLauncher() != null
                ? embedded.getLauncher().getVersionCode() : 0;
        return embeddedCode > cacheCode ? embedded : cache;
    }

    public synchronized LauncherManifest getManifest(Context context) {
        if (cachedManifest != null) {
            return cachedManifest;
        }
        // v1.28: manifest embutido no APK (assets/manifest.json).
        // Primeira instalacao sem rede nao fica sem as informacoes
        // do download; o da internet continua mandando quando chega.
        // Ciclo seguinte: entre cache e embutido vale o mais novo.
        cachedManifest = pickNewer(loadFromCacheFile(context),
                loadFromAssets(context));
        return cachedManifest;
    }

    public void fetchManifest(Context context, ManifestCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(Links.MANIFEST_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", getUserAgent());
                conn.setRequestProperty("Accept", "application/json");

                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    StringBuilder sb = new StringBuilder();
                    try (InputStream is = conn.getInputStream();
                         BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line).append('\n');
                        }
                    }
                    String json = sb.toString().trim();
                    LauncherManifest manifest = gson.fromJson(json, LauncherManifest.class);

                    if (isValid(manifest)) {
                        synchronized (ManifestManager.this) {
                            cachedManifest = manifest;
                        }
                        saveToCacheFile(context, json);
                        if (callback != null) {
                            mainHandler.post(() -> callback.onSuccess(manifest));
                        }
                        return;
                    } else {
                        throw new IllegalStateException("Invalid manifest format or schema");
                    }
                } else {
                    throw new IllegalStateException("HTTP error response: " + responseCode);
                }
            } catch (Exception e) {
                Log.w(TAG, "Manifest fetch failed, attempting cache fallback: " + e.getMessage());
                LauncherManifest fallback = pickNewer(
                        loadFromCacheFile(context), loadFromAssets(context));
                synchronized (ManifestManager.this) {
                    if (fallback != null) {
                        cachedManifest = fallback;
                    }
                }
                if (callback != null) {
                    mainHandler.post(() -> callback.onError(e, fallback));
                }
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private synchronized void saveToCacheFile(Context context, String json) {
        if (context == null || json == null || json.isEmpty()) return;
        try {
            File cacheFile = new File(context.getFilesDir(), CACHE_FILE_NAME);
            // Ciclo2: escrita atomica (temporario + rename); matar o
            // app no meio nao deixa cache truncado.
            File tmpFile = new File(context.getFilesDir(), CACHE_FILE_NAME + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmpFile)) {
                fos.write(json.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (!tmpFile.renameTo(cacheFile)) {
                tmpFile.delete();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error saving manifest to cache", e);
        }
    }

    private LauncherManifest loadFromAssets(Context context) {
        if (context == null) return null;
        try (InputStream is = context.getAssets().open("manifest.json");
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            LauncherManifest manifest = gson.fromJson(sb.toString(), LauncherManifest.class);
            return isValid(manifest) ? manifest : null;
        } catch (Exception e) {
            Log.w(TAG, "Manifest embutido indisponivel: " + e.getMessage());
            return null;
        }
    }

    private synchronized LauncherManifest loadFromCacheFile(Context context) {
        if (context == null) return null;
        try {
            File cacheFile = new File(context.getFilesDir(), CACHE_FILE_NAME);
            if (!cacheFile.exists() || cacheFile.length() == 0) return null;

            StringBuilder sb = new StringBuilder();
            try (FileInputStream fis = new FileInputStream(cacheFile);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            LauncherManifest manifest = gson.fromJson(sb.toString(), LauncherManifest.class);
            // Cache invalido nao pode vencer o manifest embutido bom.
            return isValid(manifest) ? manifest : null;
        } catch (Exception e) {
            Log.e(TAG, "Error loading manifest from cache", e);
            return null;
        }
    }
}
