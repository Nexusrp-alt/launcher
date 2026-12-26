package com.glory.launcher.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import com.glory.launcher.util.StorageSpaceChecker;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.glory.Config;
import com.glory.Utils;
import com.glory.game.R;
import com.glory.launcher.activities.DataDownloadActivity;
import com.glory.launcher.activities.MainActivity;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.network.model.LauncherManifest;
import com.glory.launcher.Preferences;
import com.glory.launcher.util.PersianUtils;
import com.glory.launcher.util.VehiclePatcher;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class DataDownloadService extends Service {

    private static final String TAG = "DataDownloadService";
    private static final String TAG_EXTRACT = "DATA_EXTRACT";
    private static final String CHANNEL_ID = "nexus_data_sync_channel";
    private static final int NOTIFICATION_ID = 2026;

    // v1.17 DOWNLOAD MAIS RAPIDO: o archive.org limita a velocidade por
    // conexao; o numero de conexoes paralelas agora e adaptativo
    // (8/12/16 conforme os nucleos do aparelho, parte minima de 8 MB).
    // As partes escrevem DIRETO no arquivo final (.part) na posicao
    // certa (RandomAccessFile), com o progresso de cada parte guardado
    // em arquivo .progress: nao existe mais a etapa de juntar as partes
    // copiando 1,7 GB de novo no disco, e a retomada continua por parte.
    // Buffers de 256 KB (antes 32 KB) em download/extracao.
    // Teto honesto: quem manda e o Wi-Fi/operadora e o espelho; mais
    // conexoes ajudam ate saturar o link, nao criam banda do nada.
    private static final int PARALLEL_MAX_PARTS = 16;
    private static final long PARALLEL_MIN_PART_SIZE = 8 * 1024 * 1024L;
    private static final int IO_BUFFER = 256 * 1024;

    private static int choosePartCount(long totalSize) {
        int cores = Runtime.getRuntime().availableProcessors();
        int count = cores >= 8 ? 16 : (cores >= 4 ? 12 : 8);
        while (count > 1 && totalSize / count < PARALLEL_MIN_PART_SIZE) count--;
        return count;
    }

    public static final String ACTION_START = "com.glory.action.START_DOWNLOAD";
    public static final String ACTION_PAUSE = "com.glory.action.PAUSE_DOWNLOAD";
    public static final String ACTION_RESUME = "com.glory.action.RESUME_DOWNLOAD";
    public static final String ACTION_CANCEL = "com.glory.action.CANCEL_DOWNLOAD";

    public enum DownloadStep {
        IDLE,
        CHECKING_SPACE,
        DOWNLOADING,
        VERIFYING,
        EXTRACTING,
        COMPLETED,
        PAUSED,
        ERROR
    }

    public static class ProgressInfo {
        public DownloadStep step = DownloadStep.IDLE;
        public long bytesDownloaded = 0;
        public long totalBytes = 0;
        public int percent = 0;
        public double speedBytesPerSec = 0;
        public long etaSeconds = 0;
        public String statusText = "";
        public String errorMessage = "";
    }

    public interface DownloadListener {
        void onProgress(ProgressInfo info);
        void onComplete();
        void onError(String message);
    }

    private static final Object lock = new Object();
    private static final List<DownloadListener> listeners = new ArrayList<>();
    private static final ProgressInfo currentProgress = new ProgressInfo();
    private static LauncherManifest activeManifest;
    private static int extractionFailures = 0;

    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean isPaused = false;
    // B5: em modo reparo o atalho "dados completos" nao pode encerrar
    // sem baixar (arquivo importante pode estar corrompido com os
    // sentinelas OK).
    private static volatile boolean repairMode = false;
    private volatile boolean isCancelled = false;
    private NotificationManager notificationManager;
    // v1.28: um pipeline por vez. Antes, toque duplo / pausar+continuar
    // rapido / cancelar e reabrir enfileiravam um segundo pipeline no
    // executor (re-conferia, re-disparava conclusao, desfazia a pausa) e
    // o servico nunca encerrava (notificacao ongoing para sempre).
    private static boolean pipelineRunning = false;
    private static String pipelineAction = null;
    private static String pendingAction = null;

    public static void addListener(DownloadListener listener) {
        synchronized (lock) {
            if (listener != null && !listeners.contains(listener)) {
                listeners.add(listener);
                listener.onProgress(currentProgress);
            }
        }
    }

    public static void removeListener(DownloadListener listener) {
        synchronized (lock) {
            listeners.remove(listener);
        }
    }

    public static ProgressInfo getCurrentProgress() {
        synchronized (lock) {
            return currentProgress;
        }
    }

    public static void setManifest(LauncherManifest manifest) {
        synchronized (lock) {
            activeManifest = manifest;
        }
    }

    public static void start(Context context, LauncherManifest manifest) {
        setManifest(manifest);
        Intent intent = new Intent(context, DataDownloadService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void pause(Context context) {
        Intent intent = new Intent(context, DataDownloadService.class);
        intent.setAction(ACTION_PAUSE);
        context.startService(intent);
    }

    public static void resume(Context context) {
        Intent intent = new Intent(context, DataDownloadService.class);
        intent.setAction(ACTION_RESUME);
        context.startService(intent);
    }

    public static void cancel(Context context) {
        Intent intent = new Intent(context, DataDownloadService.class);
        intent.setAction(ACTION_CANCEL);
        context.startService(intent);
    }

    // Ideia 1: modo reparo. A VerifyRepairActivity chama este metodo quando
    // a verificacao achou arquivo faltando: se o pacote em cache estiver
    // valido, o servico so re-extrai (runRepairPipeline); se nao estiver,
    // cai no pipeline normal, que baixa so o que falta/estragou.
    public static final String ACTION_REPAIR = "com.glory.action.REPAIR_DOWNLOAD";

    public static void startRepair(Context context, LauncherManifest manifest) {
        setManifest(manifest);
        Intent intent = new Intent(context, DataDownloadService.class);
        intent.setAction(ACTION_REPAIR);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;

        String action = intent.getAction();
        if (ACTION_START.equals(action) || ACTION_REPAIR.equals(action)) {
            startForegroundNotification(
                    ACTION_REPAIR.equals(action) ? "Preparando reparo..." : "Preparando download...", 0);
            requestPipeline(action);
        } else if (ACTION_PAUSE.equals(action)) {
            boolean running;
            synchronized (lock) { running = pipelineRunning; }
            if (!running && currentProgress.step != DownloadStep.DOWNLOADING
                    && currentProgress.step != DownloadStep.EXTRACTING
                    && currentProgress.step != DownloadStep.CHECKING_SPACE
                    && currentProgress.step != DownloadStep.VERIFYING) {
                // Ciclo2: pausar sem download vivo criava servico
                // zumbi (sem foreground, nunca encerrava).
                stopSelf();
                return START_NOT_STICKY;
            }
            isPaused = true;
            updateProgress(DownloadStep.PAUSED, currentProgress.bytesDownloaded, currentProgress.totalBytes,
                    currentProgress.percent, 0, 0, "Download pausado");
        } else if (ACTION_RESUME.equals(action)) {
            synchronized (lock) {
                if (pipelineRunning) {
                    // Pipeline ainda vivo (pausa nao tinha saido dos loops):
                    // so despausa, sem enfileirar outro por cima.
                    isPaused = false;
                    return START_NOT_STICKY;
                }
            }
            // Ciclo2: vale o PASSO pausado, nao o isPaused da instancia:
            // servico recriado (sistema matou o anterior) nascia com
            // isPaused=false e o Continuar nao fazia nada.
            if (isPaused || currentProgress.step == DownloadStep.PAUSED) {
                // Retoma no mesmo modo (reparo continua reparo).
                startForegroundNotification("Preparando download...", currentProgress.percent);
                requestPipeline(repairMode ? ACTION_REPAIR : ACTION_START);
            } else {
                stopSelf();
            }
        } else if (ACTION_CANCEL.equals(action)) {
            isCancelled = true;
            synchronized (lock) {
                pendingAction = null;
                if (pipelineRunning) {
                    // A thread ainda esta escrevendo: quem encerra e o
                    // fim do pipeline, nao o cancelamento na hora.
                    return START_NOT_STICKY;
                }
            }
            // Marca IDLE para a tela de download poder recomecar ao reabrir.
            updateProgress(DownloadStep.IDLE, currentProgress.bytesDownloaded, currentProgress.totalBytes,
                    currentProgress.percent, 0, 0, "");
            stopForeground(true);
            stopSelf();
        }

        return START_NOT_STICKY;
    }

    private void requestPipeline(String action) {
        synchronized (lock) {
            if (pipelineRunning) {
                if (!isCancelled && action.equals(pipelineAction)) {
                    // Ja esta fazendo exatamente isso (toque duplo).
                    // Ciclo2: mesmo pausado nao vira pendente -- pendente
                    // arrancava sozinho ao sair da pausa, desfazendo o
                    // Pausar do jogador. Continuar e o ACTION_RESUME.
                    return;
                }
                pendingAction = action; // roda quando o atual sair
                return;
            }
            pipelineRunning = true;
            pipelineAction = action;
        }
        launchPipeline(action);
    }

    private void launchPipeline(String action) {
        repairMode = ACTION_REPAIR.equals(action);
        isPaused = false;
        isCancelled = false;
        downloadExecutor.execute(() -> {
            try {
                if (ACTION_REPAIR.equals(action)) {
                    runRepairPipeline();
                } else {
                    runDownloadPipeline();
                }
            } finally {
                String next = null;
                synchronized (lock) {
                    if (pendingAction != null) {
                        next = pendingAction;
                        pendingAction = null;
                        pipelineAction = next;
                    } else {
                        pipelineRunning = false;
                        pipelineAction = null;
                    }
                }
                if (next != null) {
                    launchPipeline(next);
                } else if (currentProgress.step == DownloadStep.COMPLETED
                        || currentProgress.step == DownloadStep.ERROR
                        || isCancelled) {
                    if (isCancelled) {
                        updateProgress(DownloadStep.IDLE, currentProgress.bytesDownloaded,
                                currentProgress.totalBytes, currentProgress.percent, 0, 0, "");
                        stopForeground(true);
                    } else {
                        // Mantem a notificacao de conclusao/erro.
                        stopForeground(false);
                    }
                    stopSelf();
                }
                // PAUSED: servico fica vivo para o Continuar.
            }
        });
    }

    // ------------------------------------------------------------------
    // B6: trava de Wi-Fi. Opcao "baixar so no Wi-Fi" ligada por padrao
    // (Configuracoes). Sem Wi-Fi o download nem comeca; se o Wi-Fi cair
    // no meio, pausa sozinho (retomada continua de onde parou).
    // ------------------------------------------------------------------
    private volatile long lastWifiCheckMs = 0;
    private volatile boolean lastWifiOk = true;

    public static boolean isWifiOnlyEnabled(Context context) {
        try {
            return Preferences.getBoolean(context, Preferences.WIFI_ONLY_DOWNLOAD, true);
        } catch (Exception e) {
            return true;
        }
    }

    /** true se a rede ativa e Wi-Fi (ou cabo/ethernet, que nao gasta chip). */
    public static boolean isOnWifi(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network network = cm.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) return false;
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        } catch (Exception e) {
            return false;
        }
    }

    /** Chamado nos loops de leitura (com freio de 2 s). Se a trava esta
     *  ligada e o Wi-Fi caiu, pausa e avisa. Retorna true se pausou. */
    private boolean pauseIfWifiLost() {
        if (isPaused || isCancelled) return true;
        long now = System.currentTimeMillis();
        if (now - lastWifiCheckMs < 2000) return !lastWifiOk && isPaused;
        lastWifiCheckMs = now;
        lastWifiOk = !isWifiOnlyEnabled(this) || isOnWifi(this);
        if (!lastWifiOk) {
            isPaused = true;
            Log.w(TAG, "B6: Wi-Fi caiu com a trava ligada — download pausado.");
            updateProgress(DownloadStep.PAUSED, currentProgress.bytesDownloaded,
                    currentProgress.totalBytes, currentProgress.percent, 0, 0,
                    "Wi-Fi caiu: download pausado para não gastar os dados do chip. "
                            + "Volte para o Wi-Fi e toque em Continuar.");
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // B5: reparo seletivo a partir do pacote em cache. Com requiredFiles
    // no manifest, descobre QUAIS arquivos importantes estao faltando/
    // corrompidos e restaura so eles de dentro dos OBBs do .7z em cache,
    // sem re-extrair os 2,6 GB inteiros e sem baixar nada. Se qualquer
    // passo falhar, devolve false e o reparo cai na re-extracao completa.
    // O .7z em cache NAO e apagado aqui (fica para o proximo reparo).
    // ------------------------------------------------------------------
    private boolean trySelectiveRepair(File gameDir, File tmpDir,
                                       List<LauncherManifest.DataFile> files,
                                       LauncherManifest.DataInfo dataInfo) {
        try {
            List<LauncherManifest.RequiredFile> required = dataInfo.getRequiredFiles();
            if (required == null || required.isEmpty()) return false;

            List<LauncherManifest.RequiredFile> broken = new ArrayList<>();
            for (LauncherManifest.RequiredFile rf : required) {
                if (rf == null || rf.getPath() == null || rf.getPath().isEmpty()) continue;
                if (isRequiredFileBroken(gameDir, rf)) {
                    broken.add(rf);
                }
            }
            if (broken.isEmpty()) {
                Log.i(TAG, "B5: nenhum arquivo importante quebrado.");
                applyVehiclePatch(gameDir);
                dispatchComplete();
                return true;
            }
            Log.i(TAG, "B5: restaurando " + broken.size() + " arquivo(s) do cache.");
            updateProgress(DownloadStep.EXTRACTING, 0, broken.size(), 0, 0, 0,
                    "Reparando " + broken.size() + " arquivo(s) sem baixar nada...");

            Set<String> wanted = new HashSet<>();
            for (LauncherManifest.RequiredFile rf : broken) wanted.add(rf.getPath());

            for (LauncherManifest.DataFile df : files) {
                File pkg = new File(tmpDir, df.getName());
                if (!pkg.isFile()) return false;
                if (isSevenZFile(df.getName())) {
                    if (!restoreFromSevenZ(pkg, tmpDir, gameDir, wanted)) return false;
                } else {
                    if (!restoreFromZip(pkg, gameDir, wanted)) return false;
                }
            }

            // Confere o resultado um a um antes de dizer que reparou.
            // Se o gta3.img foi restaurado ao original, ele confere aqui
            // contra o manifest; o patch de veiculos e reaplicado logo
            // depois, antes de concluir.
            for (LauncherManifest.RequiredFile rf : broken) {
                if (isRequiredFileBroken(gameDir, rf)) {
                    Log.w(TAG, "B5: " + rf.getPath() + " continua quebrado, re-extraindo tudo.");
                    return false;
                }
            }
            applyVehiclePatch(gameDir);
            dispatchComplete();
            return true;
        } catch (Exception e) {
            Log.e(TAG, "B5: reparo seletivo falhou, cai na re-extracao: " + e.getMessage(), e);
            return false;
        }
    }

    /** V1.15: um requiredFile esta quebrado quando falta, tem tamanho
     *  errado ou SHA-256 errado — EXCETO o texdb/gta3.img com o patch de
     *  veiculos brasileiros aplicado e aceito (VehiclePatcher): o IMG
     *  com patch muda de tamanho/hash de proposito e nao pode ser
     *  "reparado" de volta ao original, senao os veiculos somem. */
    private boolean isRequiredFileBroken(File gameDir,
                                         LauncherManifest.RequiredFile rf) {
        File f = new File(gameDir, rf.getPath());
        if (VehiclePatcher.IMG_RELATIVE_PATH.equals(rf.getPath())
                && f.isFile()
                && VehiclePatcher.isAcceptedPatchedImg(gameDir)) {
            return false;
        }
        return !f.isFile()
                || (rf.getSize() > 0 && f.length() != rf.getSize())
                || (rf.getSha256() != null && !rf.getSha256().trim().isEmpty()
                    && !verifySha256(f, rf.getSha256()));
    }

    /** V1.15: aplica (ou reaplica) o patch de veiculos brasileiros no
     *  fim da instalacao/reparo, ja em thread de fundo. Falha do patch
     *  nunca falha a instalacao: o jogo abre com os modelos originais e
     *  o fluxo de jogar tenta de novo. */
    private void applyVehiclePatch(File gameDir) {
        try {
            if (VehiclePatcher.needsPatch(this, gameDir)) {
                updateProgress(DownloadStep.EXTRACTING,
                        currentProgress.totalBytes, currentProgress.totalBytes,
                        100, 0, 0, "Instalando veículos brasileiros do Nexus...");
            }
            VehiclePatcher.Result result = VehiclePatcher.ensurePatch(this, gameDir);
            Log.i(TAG, "Patch de veiculos apos instalacao/reparo: " + result);
        } catch (Exception e) {
            Log.w(TAG, "Patch de veiculos falhou apos instalacao/reparo: "
                    + e.getMessage());
        }
    }

    /** Extrai do .7z um OBB por vez (pico de disco = maior OBB) e restaura
     *  dele so as entradas pedidas. Ordem alfabetica: patch por ultimo. */
    private boolean restoreFromSevenZ(File sevenZ, File tmpDir, File gameDir,
                                      Set<String> wanted) throws Exception {
        List<String> obbNames = new ArrayList<>();
        SevenZFile lister = new SevenZFile(sevenZ);
        try {
            SevenZArchiveEntry e;
            while ((e = lister.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (!e.isDirectory() && name.toLowerCase(Locale.US).endsWith(".obb")) {
                    obbNames.add(name);
                }
            }
        } finally {
            lister.close();
        }
        if (obbNames.isEmpty()) return false;
        Collections.sort(obbNames, String::compareToIgnoreCase);

        File repairDir = new File(tmpDir, "repair_obb");
        if (!repairDir.exists()) repairDir.mkdirs();
        byte[] buffer = new byte[IO_BUFFER];

        for (String obbName : obbNames) {
            if (isCancelled || isPaused) return false;
            File obbFile = new File(repairDir, new File(obbName).getName());
            SevenZFile szf = new SevenZFile(sevenZ);
            boolean found = false;
            try {
                SevenZArchiveEntry entry;
                while ((entry = szf.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (!name.equals(obbName)) continue;
                    found = true;
                    try (OutputStream os = new FileOutputStream(obbFile)) {
                        int read;
                        while ((read = szf.read(buffer)) != -1) {
                            if (isCancelled || isPaused) return false;
                            os.write(buffer, 0, read);
                        }
                        os.flush();
                    }
                    break;
                }
            } finally {
                szf.close();
            }
            if (!found) return false;
            boolean ok = restoreFromZip(obbFile, gameDir, wanted);
            if (obbFile.exists()) obbFile.delete();
            if (!ok) return false;
        }
        repairDir.delete();
        return true;
    }

    /** Restaura de um ZIP/OBB so as entradas em wanted (zip-slip barrado,
     *  escrita em .nexus_new + rename, igual a extracao completa). */
    private boolean restoreFromZip(File zip, File gameDir, Set<String> wanted) throws Exception {
        String gameCanonical = gameDir.getCanonicalPath();
        byte[] buffer = new byte[IO_BUFFER];
        try (ZipFile zf = new ZipFile(zip)) {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                while (name.startsWith("/")) name = name.substring(1);
                if (!wanted.contains(name)) continue;
                if (isCancelled || isPaused) return false;

                File target = new File(gameDir, name);
                if (!target.getCanonicalPath().startsWith(gameCanonical + File.separator)) {
                    throw new SecurityException("Zip slip no reparo: " + name);
                }
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                File tmpNew = new File(parent, target.getName() + ".nexus_new");
                if (tmpNew.exists()) tmpNew.delete();
                try (InputStream in = zf.getInputStream(entry);
                     OutputStream os = new FileOutputStream(tmpNew)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (isCancelled || isPaused) {
                            tmpNew.delete();
                            return false;
                        }
                        os.write(buffer, 0, read);
                    }
                    os.flush();
                }
                if (target.exists()) target.delete();
                if (!tmpNew.renameTo(target)) {
                    tmpNew.delete();
                    return false;
                }
                Log.i(TAG, "B5: restaurado " + name);
            }
        }
        return true;
    }

    private void runDownloadPipeline() {
        LauncherManifest manifest;
        synchronized (lock) {
            manifest = activeManifest;
            if (manifest == null) {
                manifest = ManifestManager.getInstance().getManifest(this);
                activeManifest = manifest;
            }
        }

        if (manifest == null || manifest.getData() == null) {
            dispatchError("Não consegui ler as informações do jogo. Confira sua internet e toque em Tentar de novo.");
            return;
        }

        LauncherManifest.DataInfo dataInfo = manifest.getData();
        List<LauncherManifest.DataFile> files = dataInfo.getFiles();
        if (files == null || files.isEmpty()) {
            dispatchError("Não consegui ler as informações do jogo. Confira sua internet e toque em Tentar de novo.");
            return;
        }

        // Dados já instalados e completos: não baixa nada de novo. Sem isso,
        // qualquer "Instalação incompleta" na tela inicial — mesmo por engano
        // do verificador — fazia o usuário baixar os 1,7 GB outra vez, porque
        // o zip já tinha sido apagado após a extração.
        MainActivity.GameDataStatus dataStatus = MainActivity.evaluateGameDataStatus(this);
        if (!repairMode && dataStatus == MainActivity.GameDataStatus.NO_PERMISSION) {
            // Permissao revogada: dados podem estar inteiros e invisiveis.
            // Nunca baixar por cima; a tela pede a permissao em portugues.
            dispatchError("Permissão de acesso a todos os arquivos desligada. "
                    + "Seus dados continuam no celular: ative a permissão para o Nexus "
                    + "nas configurações e volte. Não baixe de novo.");
            return;
        }
        if (!repairMode && dataStatus == MainActivity.GameDataStatus.COMPLETE) {
            // V1.15: dados completos mas patch de veiculos ainda nao
            // aplicado (ex.: acabou de atualizar o launcher): aplica
            // aqui tambem, sem baixar nada.
            applyVehiclePatch(new File(Config.GAME_PATH));
            dispatchComplete();
            return;
        }

        String gamePath = Config.GAME_PATH;
        if (gamePath == null || gamePath.isEmpty()) {
            gamePath = "/storage/emulated/0/NexusMobile/";
            Config.setGamePath(gamePath);
        }
        File gameDir = new File(gamePath);
        if (!gameDir.exists()) {
            gameDir.mkdirs();
        }

        File tmpDir = new File(gameDir, ".nexus_tmp");
        if (!tmpDir.exists()) {
            tmpDir.mkdirs();
        }

        // If extraction failure happened on attempt 1, and zip exists, jump straight to extraction
        if (extractionFailures == 1) {
            boolean allZipsPresent = true;
            for (LauncherManifest.DataFile df : files) {
                File zipFile = new File(tmpDir, df.getName());
                if (!zipFile.exists() || zipFile.length() == 0) {
                    allZipsPresent = false;
                    break;
                }
            }
            if (allZipsPresent) {
                Log.i(TAG_EXTRACT, "Retry attempt 1: Re-extracting existing zip files without re-downloading.");
                performExtraction(gameDir, tmpDir, files, dataInfo);
                return;
            }
        } else if (extractionFailures >= 2) {
            // Ciclo2: pacote ja passou no SHA-256 antes de extrair; falha de
            // extracao nao e pacote corrompido. Nao apagar o download: zera o
            // contador e o fluxo re-extrai o que ja esta no disco.
            Log.w(TAG_EXTRACT, "Retry attempt 2: keeping downloaded package, re-extracting.");
            extractionFailures = 0;
        }

        String baseUrl = dataInfo.getBaseUrl();
        if (baseUrl == null) baseUrl = "";
        if (!baseUrl.isEmpty() && !baseUrl.endsWith("/")) {
            baseUrl += "/";
        }

        long overallTotalBytes = 0;
        final AtomicLong overallBytesDownloaded = new AtomicLong(0);

        // Pre-query file headers if size == 0 to determine total size and space needed
        long totalZipBytes = 0;
        for (LauncherManifest.DataFile df : files) {
            long sz = df.getSize();
            if (sz <= 0) {
                sz = queryFileSize(baseUrl + df.getName());
                if (sz > 0) df.setSize(sz);
            }
            totalZipBytes += sz;
        }

        // Ciclo3: conta o ja baixado ANTES da checagem de espaco e
        // desconta (com teto no zip): o livre ja exclui esses bytes,
        // cobrar o zip inteiro de novo barrava a retomada.
        long alreadyDownloadedBytes = 0;
        for (LauncherManifest.DataFile df : files) {
            if (df != null && df.getName() != null) {
                alreadyDownloadedBytes += countExistingBytes(df, tmpDir);
            }
        }

        // Espaco livre necessario: mesma conta do StorageSpaceChecker
        // (zip + extractedSize do manifest + 100 MB + 256 MB se .7z),
        // menos o ja baixado. A tela de download ja avisa antes de
        // comecar (ideia 2); isto aqui e a rede de seguranca caso o
        // espaco mude no meio do caminho.
        long neededBytes = StorageSpaceChecker.requiredBytes(dataInfo, files,
                alreadyDownloadedBytes);
        if (totalZipBytes > 0 && !StorageSpaceChecker.hasEnoughSpace(gameDir, neededBytes)) {
            dispatchError("Espaço insuficiente no aparelho. Libere pelo menos "
                    + PersianUtils.formatBytes(neededBytes)
                    + " e tente de novo (o que já baixou foi descontado e continua guardado).");
            return;
        }

        overallTotalBytes = totalZipBytes;

        overallBytesDownloaded.addAndGet(alreadyDownloadedBytes);

        // Mostra o que já existe no disco em vez de zerar a tela: sem isso,
        // cada retomada exibia "0 byte de 0 byte" e parecia que tudo o que
        // já tinha baixado se perdeu, quando as partes estavam intactas.
        updateProgress(DownloadStep.CHECKING_SPACE, overallBytesDownloaded.get(), overallTotalBytes,
                overallTotalBytes > 0 ? (int) ((overallBytesDownloaded.get() * 100) / overallTotalBytes) : 0,
                0, 0, "Conferindo o espaço livre no celular...");

        for (int i = 0; i < files.size(); i++) {
            if (isCancelled) return;
            if (isPaused) return;

            LauncherManifest.DataFile df = files.get(i);
            File completeFile = new File(tmpDir, df.getName());
            File partFile = new File(tmpDir, df.getName() + ".part");

            // Zip em cache com tamanho certo mas SHA-256 errado e lixo: nao
            // confia nele, apaga e baixa de novo. Sem isso um zip corrompido
            // ia direto para a extracao e so falhava la dentro.
            if (completeFile.exists() && df.getSize() > 0 && completeFile.length() == df.getSize()
                    && df.getSha256() != null && !df.getSha256().trim().isEmpty()
                    && !verifySha256(completeFile, df.getSha256())) {
                Log.w(TAG, "Zip em cache corrompido (SHA-256 nao confere), baixando de novo: " + df.getName());
                overallBytesDownloaded.addAndGet(-completeFile.length());
                completeFile.delete();
            }

            if (!completeFile.exists() || (df.getSize() > 0 && completeFile.length() != df.getSize())) {
                // B6: com a trava ligada e sem Wi-Fi, nem comeca a baixar
                if (isWifiOnlyEnabled(this) && !isOnWifi(this)) {
                    isPaused = true;
                    updateProgress(DownloadStep.PAUSED, overallBytesDownloaded.get(),
                            overallTotalBytes,
                            overallTotalBytes > 0
                                    ? (int) ((overallBytesDownloaded.get() * 100) / overallTotalBytes) : 0,
                            0, 0,
                            "Baixar só no Wi-Fi está ligado e você não está no Wi-Fi. "
                                    + "O download é de 1,7 GB: conecte no Wi-Fi e toque em Continuar, "
                                    + "ou desligue a opção em Configurações.");
                    return;
                }
                boolean downloadSuccess = false;

                // Download em paralelo por partes (HTTP Range): cada parte
                // baixa ao mesmo tempo numa conexão própria. O archive.org
                // limita a velocidade por conexão, então 6 conexões chegam
                // bem mais rápido que uma só. A retomada é por parte: cada
                // parte tem seu arquivo próprio e recomeça de onde parou.
                // Se já existe um .part de download de uma conexão só (v1.2),
                // continua nele; se o servidor não aceitar Range, volta para
                // o download de uma conexão só.
                boolean hasPartFiles = hasPartFiles(tmpDir, df.getName());
                boolean hasDirect = layoutFileFor(tmpDir, df.getName()).exists();
                boolean hasSinglePart = !hasDirect && partFile.exists() && partFile.length() > 0;
                boolean parallelAttempted = false;
                if (hasPartFiles || hasDirect || (!hasSinglePart && df.getSize() > 0
                        && serverSupportsRange(baseUrl + df.getName()))) {
                    parallelAttempted = true;
                    // Retomada por parte: uma falha passageira de UMA parte
                    // (espelho lento, conexão cortada) não pode jogar fora
                    // tudo o que já baixou. Tenta o paralelo 3 vezes — cada
                    // parte continua de onde parou no disco — e só depois
                    // cai para o download de uma conexão só.
                    for (int attempt = 0; attempt < 3 && !downloadSuccess; attempt++) {
                        if (isPaused || isCancelled) return;
                        downloadSuccess = downloadFileParallel(df, baseUrl, tmpDir,
                                overallBytesDownloaded, overallTotalBytes);
                        if (!downloadSuccess && (isPaused || isCancelled)) return;
                        if (!downloadSuccess && attempt < 2) {
                            try {
                                Thread.sleep(1000L * (attempt + 1));
                            } catch (InterruptedException ignored) {}
                        }
                    }
                }
                if (!downloadSuccess && parallelAttempted) {
                    // Paralelo falhou de vez: o .part direto tem buracos
                    // (nao e prefixo), entao a conexao unica NAO pode
                    // retomar dele. Apaga estado parcial, abate a contagem
                    // e baixa limpo numa conexao so. (Sem tentativa
                    // paralela, o .part antigo continua retomavel.)
                    long stalePartBytes = countExistingBytes(df, tmpDir);
                    deletePartFiles(tmpDir, df.getName());
                    deleteDirectState(tmpDir, df.getName());
                    if (partFile.exists()) partFile.delete();
                    if (stalePartBytes > 0) {
                        overallBytesDownloaded.addAndGet(-stalePartBytes);
                    }
                }
                if (!downloadSuccess) {
                    downloadSuccess = downloadFileSingle(df, baseUrl, tmpDir,
                            overallBytesDownloaded, overallTotalBytes);
                    if (!downloadSuccess) return; // erro já avisado, ou pausa/cancelamento
                }

                // Verify SHA-256 only if non-empty
                if (df.getSha256() != null && !df.getSha256().trim().isEmpty()) {
                    updateProgress(DownloadStep.VERIFYING, overallBytesDownloaded.get(), overallTotalBytes,
                            100, 0, 0, "Conferindo se o arquivo baixou certo...");
                    if (!verifySha256(partFile, df.getSha256())) {
                        partFile.delete();
                        dispatchError("O arquivo baixado veio estragado e foi apagado. Toque em Tentar de novo, de preferência no Wi-Fi.");
                        return;
                    }
                }

                // Rename .part to final zip (ciclo2: conferir o rename;
                // sem conferir, a extracao dizia "pacote sumiu")
                if (completeFile.exists()) completeFile.delete();
                if (!partFile.renameTo(completeFile)) {
                    dispatchError("Não consegui guardar o pacote baixado no celular. Confira o espaço livre e toque em Tentar de novo.");
                    return;
                }
            }
        }

        performExtraction(gameDir, tmpDir, files, dataInfo);
    }

    // Ideia 1: pipeline de reparo. Pacote em cache valido (tamanho +
    // SHA-256 do manifest) = so re-extrai, sem baixar nada — e o caso de
    // quem tem os dados extraidos incompletos mas o .7z intacto em
    // .nexus_tmp/. Pacote ausente ou corrompido = cai no pipeline normal,
    // que baixa so esse pacote (o fluxo normal ja pula o que estiver
    // completo e valido). Nao mexe no endereco do servidor nem nas URLs.
    private void runRepairPipeline() {
        LauncherManifest manifest;
        synchronized (lock) {
            manifest = activeManifest;
            if (manifest == null) {
                manifest = ManifestManager.getInstance().getManifest(this);
                activeManifest = manifest;
            }
        }

        if (manifest == null || manifest.getData() == null) {
            dispatchError("Não consegui ler as informações do jogo. Confira sua internet e toque em Tentar de novo.");
            return;
        }

        LauncherManifest.DataInfo dataInfo = manifest.getData();
        List<LauncherManifest.DataFile> files = dataInfo.getFiles();
        if (files == null || files.isEmpty()) {
            dispatchError("Não consegui ler as informações do jogo. Confira sua internet e toque em Tentar de novo.");
            return;
        }

        if (!Utils.hasStoragePermission(this)) {
            dispatchError("Permissão de acesso a todos os arquivos desligada. "
                    + "Seus dados continuam no celular: ative a permissão para o Nexus "
                    + "nas configurações e volte. Não baixe de novo.");
            return;
        }
        // Reaproveita a melhor pasta conhecida (completa vence parcial).
        MainActivity.evaluateGameDataStatus(this);
        String gamePath = Config.GAME_PATH;
        if (gamePath == null || gamePath.isEmpty()) {
            gamePath = "/storage/emulated/0/NexusMobile/";
            Config.setGamePath(gamePath);
        }
        File gameDir = new File(gamePath);
        if (!gameDir.exists()) {
            gameDir.mkdirs();
        }
        File tmpDir = new File(gameDir, ".nexus_tmp");
        if (!tmpDir.exists()) {
            tmpDir.mkdirs();
        }

        boolean allZipsValid = true;
        for (LauncherManifest.DataFile df : files) {
            File zipFile = new File(tmpDir, df.getName());
            if (!zipFile.exists() || !zipFile.isFile()) {
                allZipsValid = false;
                break;
            }
            if (df.getSize() > 0 && zipFile.length() != df.getSize()) {
                allZipsValid = false;
                break;
            }
            String sha = df.getSha256();
            if (sha != null && !sha.trim().isEmpty()
                    && !verifySha256(zipFile, sha)) {
                allZipsValid = false;
                break;
            }
        }

        if (allZipsValid) {
            // B5: primeiro tenta restaurar so o arquivo quebrado
            if (trySelectiveRepair(gameDir, tmpDir, files, dataInfo)) return;
            if (isCancelled || isPaused) return;
            Log.i(TAG, "Reparo: pacote em cache valido, re-extraindo sem baixar.");
            updateProgress(DownloadStep.VERIFYING, 0, 0, 100, 0, 0,
                    "Pacote guardado no celular. Instalando os arquivos de novo...");
            performExtraction(gameDir, tmpDir, files, dataInfo);
            return;
        }

        Log.i(TAG, "Reparo: pacote ausente ou corrompido, baixando o que falta.");
        runDownloadPipeline();
    }

    // ------------------------------------------------------------------
    // Download em paralelo por partes (HTTP Range)
    // ------------------------------------------------------------------

    /**
     * Testa se o servidor aceita HTTP Range com um pedido pequeno
     * (bytes=0-0). Só o 206 prova que o Range funciona: um 200 com
     * Accept-Ranges só diz que o servidor anuncia Range, mas pode ignorar
     * o pedido na prática. Sem 206 não dá para baixar em paralelo; o
     * chamador volta para o download de uma conexão só.
     */
    private boolean serverSupportsRange(String fileUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(fileUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", ManifestManager.getUserAgent());
            conn.setRequestProperty("Range", "bytes=0-0");
            return conn.getResponseCode() == HttpURLConnection.HTTP_PARTIAL;
        } catch (Exception e) {
            Log.w(TAG, "Range probe falhou: " + e.getMessage());
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Arquivo de uma parte do download. Termina em ".part" para o
     *  hasInterruptedInstall() da MainActivity continuar detectando a
     *  instalação interrompida. */
    private static File partFileFor(File tmpDir, String baseName, int index) {
        return new File(tmpDir, baseName + "." + index + ".part");
    }

    private boolean hasPartFiles(File tmpDir, String baseName) {
        for (int i = 0; i < PARALLEL_MAX_PARTS; i++) {
            if (partFileFor(tmpDir, baseName, i).exists()) return true;
        }
        return false;
    }

    private void deletePartFiles(File tmpDir, String baseName) {
        for (int i = 0; i < PARALLEL_MAX_PARTS; i++) {
            File pf = partFileFor(tmpDir, baseName, i);
            if (pf.exists()) pf.delete();
        }
    }

    // ---- Estado do download direto (v1.17) ----
    // .part = arquivo final pre-alocado; cada parte escreve na sua faixa.
    // <nome>.parts-layout guarda "partCount totalSize"; <nome>.<i>.progress
    // guarda quantos bytes da parte i ja estao gravados (retomada exata,
    // mesmo se o app for morto no meio).
    private static File layoutFileFor(File tmpDir, String baseName) {
        return new File(tmpDir, baseName + ".parts-layout");
    }

    private static File progressFileFor(File tmpDir, String baseName, int index) {
        return new File(tmpDir, baseName + "." + index + ".progress");
    }

    private static long[] readLayout(File tmpDir, String baseName) {
        try {
            File f = layoutFileFor(tmpDir, baseName);
            if (!f.isFile()) return null;
            String text = new String(java.nio.file.Files.readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.US_ASCII).trim();
            String[] bits = text.split("\\s+");
            if (bits.length != 2) return null;
            long count = Long.parseLong(bits[0]);
            long total = Long.parseLong(bits[1]);
            if (count < 2 || count > PARALLEL_MAX_PARTS || total <= 0) return null;
            return new long[]{count, total};
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeLayout(File tmpDir, String baseName, int partCount, long totalSize)
            throws IOException {
        File f = layoutFileFor(tmpDir, baseName);
        try (FileOutputStream out = new FileOutputStream(f, false)) {
            out.write((partCount + " " + totalSize).getBytes(
                    java.nio.charset.StandardCharsets.US_ASCII));
            out.flush();
            out.getFD().sync();
        }
    }

    private static long readProgress(File progressFile) {
        try {
            if (!progressFile.isFile()) return 0;
            String text = new String(java.nio.file.Files.readAllBytes(progressFile.toPath()),
                    java.nio.charset.StandardCharsets.US_ASCII).trim();
            long value = Long.parseLong(text);
            return Math.max(0, value);
        } catch (Exception e) {
            return 0;
        }
    }

    private static void writeProgress(File progressFile, long bytes) {
        try (FileOutputStream out = new FileOutputStream(progressFile, false)) {
            out.write(Long.toString(bytes).getBytes(
                    java.nio.charset.StandardCharsets.US_ASCII));
            out.flush();
            out.getFD().sync();
        } catch (Exception ignored) {}
    }

    private static void deleteDirectState(File tmpDir, String baseName) {
        layoutFileFor(tmpDir, baseName).delete();
        for (int i = 0; i < PARALLEL_MAX_PARTS; i++) {
            progressFileFor(tmpDir, baseName, i).delete();
        }
    }

    /** Ciclo3: total ja baixado (todos os arquivos do manifest) para a
     *  conta de espaco das telas descontar. So le tamanhos/.progress
     *  pequenos, nao le o pacote. Qualquer erro devolve 0 (conta antiga,
     *  conservadora: nunca libera espaco que nao existe). */
    public static long existingDownloadBytes(LauncherManifest manifest) {
        try {
            if (manifest == null || manifest.getData() == null
                    || manifest.getData().getFiles() == null
                    || Config.GAME_PATH == null || Config.GAME_PATH.isEmpty()) {
                return 0;
            }
            File tmpDir = new File(Config.GAME_PATH, ".nexus_tmp");
            long sum = 0;
            for (LauncherManifest.DataFile df : manifest.getData().getFiles()) {
                if (df != null && df.getName() != null) {
                    sum += countExistingBytes(df, tmpDir);
                }
            }
            return Math.max(0L, sum);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Bytes ja baixados: arquivo completo, soma dos .progress do
     *  download direto, soma das partes legadas ou o .part de uma
     *  conexao so. Arquivo "completo" com tamanho errado conta 0.
     *  Ciclo3: static (so usa helpers static) p/ existingDownloadBytes. */
    private static long countExistingBytes(LauncherManifest.DataFile df, File tmpDir) {
        File completeFile = new File(tmpDir, df.getName());
        if (completeFile.exists()) {
            if (df.getSize() <= 0 || completeFile.length() == df.getSize()) {
                return completeFile.length();
            }
            return 0;
        }
        long[] layout = readLayout(tmpDir, df.getName());
        if (layout != null && (df.getSize() <= 0 || layout[1] == df.getSize())) {
            int partCount = (int) layout[0];
            long totalSize = layout[1];
            long partSize = (totalSize + partCount - 1) / partCount;
            long sum = 0;
            for (int i = 0; i < partCount; i++) {
                long start = i * partSize;
                long end = Math.min(totalSize - 1, (i + 1) * partSize - 1);
                long partLen = end - start + 1;
                sum += Math.min(readProgress(progressFileFor(tmpDir, df.getName(), i)), partLen);
            }
            return sum;
        }
        long sum = 0;
        boolean anyPart = false;
        for (int i = 0; i < PARALLEL_MAX_PARTS; i++) {
            File pf = partFileFor(tmpDir, df.getName(), i);
            if (pf.exists()) {
                anyPart = true;
                sum += pf.length();
            }
        }
        if (anyPart) return sum;
        File partFile = new File(tmpDir, df.getName() + ".part");
        return partFile.exists() ? partFile.length() : 0;
    }

    /**
     * Baixa em PARALELO adaptativo (8/12/16 conexoes) escrevendo cada
     * parte DIRETO no .part final, na faixa certa: sem etapa de juncao
     * copiando o arquivo inteiro de novo. Retomada por parte via
     * .progress. Partes legadas (arquivos separados de versoes antigas)
     * sao reaproveitadas e juntadas com FileChannel.transferTo.
     */
    private boolean downloadFileParallel(LauncherManifest.DataFile df, String baseUrl, File tmpDir,
                                         AtomicLong overallDownloaded, long overallTotal) {
        String fileUrl = baseUrl + df.getName();
        long totalSize = df.getSize();
        if (totalSize <= 0) return false;

        boolean hasLegacyParts = hasPartFiles(tmpDir, df.getName());
        long[] layout = readLayout(tmpDir, df.getName());
        boolean direct = !hasLegacyParts;
        int partCount;
        if (hasLegacyParts) {
            // Layout legado era fixo em 6 partes (v1.3-v1.16).
            int maxIndex = -1;
            for (int i = 0; i < PARALLEL_MAX_PARTS; i++) {
                if (partFileFor(tmpDir, df.getName(), i).exists()) maxIndex = i;
            }
            partCount = Math.max(6, maxIndex + 1);
        } else if (layout != null && layout[1] == totalSize) {
            partCount = (int) layout[0];
        } else {
            if (layout != null) {
                // Layout de outro tamanho de arquivo: estado invalido.
                deleteDirectState(tmpDir, df.getName());
                File stale = new File(tmpDir, df.getName() + ".part");
                if (stale.exists()) stale.delete();
            }
            partCount = choosePartCount(totalSize);
        }
        if (partCount <= 1) return false;

        long partSize = (totalSize + partCount - 1) / partCount;
        long[] partStarts = new long[partCount];
        long[] partEnds = new long[partCount];
        AtomicLong fileDownloaded = new AtomicLong(0);
        File merged = new File(tmpDir, df.getName() + ".part");

        if (direct) {
            try {
                writeLayout(tmpDir, df.getName(), partCount, totalSize);
                // Pre-aloca o arquivo final uma vez; as partes escrevem
                // nas suas faixas sem precisar juntar depois.
                try (RandomAccessFile raf = new RandomAccessFile(merged, "rw")) {
                    if (raf.length() != totalSize) raf.setLength(totalSize);
                }
            } catch (Exception e) {
                Log.e(TAG, "Nao deu para preparar o download direto", e);
                return false;
            }
        }

        for (int i = 0; i < partCount; i++) {
            partStarts[i] = i * partSize;
            partEnds[i] = Math.min(totalSize - 1, (i + 1) * partSize - 1);
            long partLen = partEnds[i] - partStarts[i] + 1;
            long existing;
            if (direct) {
                existing = Math.min(
                        readProgress(progressFileFor(tmpDir, df.getName(), i)), partLen);
            } else {
                File pf = partFileFor(tmpDir, df.getName(), i);
                existing = pf.exists() ? pf.length() : 0;
                if (existing > partLen) {
                    overallDownloaded.addAndGet(-existing);
                    pf.delete();
                    existing = 0;
                }
            }
            fileDownloaded.addAndGet(existing);
        }
        Log.i(TAG, "Download paralelo " + (direct ? "direto" : "legado")
                + ": " + partCount + " conexoes, ja baixado "
                + fileDownloaded.get() + " de " + totalSize);

        final long[] reportState = new long[]{System.currentTimeMillis(), overallDownloaded.get()};
        ExecutorService pool = Executors.newFixedThreadPool(partCount);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < partCount; i++) {
            final int idx = i;
            futures.add(pool.submit(new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    if (direct) {
                        return downloadPartDirect(fileUrl, merged,
                                progressFileFor(tmpDir, df.getName(), idx),
                                partStarts[idx], partEnds[idx],
                                fileDownloaded, overallDownloaded, overallTotal, reportState);
                    }
                    return downloadPart(fileUrl, partFileFor(tmpDir, df.getName(), idx),
                            partStarts[idx], partEnds[idx],
                            fileDownloaded, overallDownloaded, overallTotal, reportState);
                }
            }));
        }
        pool.shutdown();
        boolean allOk = true;
        try {
            for (Future<Boolean> f : futures) {
                if (!f.get()) allOk = false;
            }
        } catch (Exception e) {
            Log.e(TAG, "Erro aguardando as partes do download", e);
            allOk = false;
        } finally {
            pool.shutdownNow();
        }
        if (!allOk || isPaused || isCancelled) return false;
        reportParallelProgress(overallDownloaded, overallTotal, reportState, true);

        if (direct) {
            // Confere cada parte pelo .progress; sem juncao nenhuma.
            for (int i = 0; i < partCount; i++) {
                long partLen = partEnds[i] - partStarts[i] + 1;
                if (readProgress(progressFileFor(tmpDir, df.getName(), i)) != partLen) {
                    return false;
                }
            }
            if (merged.length() != totalSize) return false;
            deleteDirectState(tmpDir, df.getName());
            return true;
        }
        return mergeParts(df, tmpDir, partCount, totalSize);
    }

    /** Baixa UMA parte direto na faixa dela do .part final. Progresso
     *  gravado a cada 8 MB e em qualquer saida (pausa/erro), entao matar
     *  o app nao perde o que ja baixou. 5 tentativas com espera crescente. */
    private boolean downloadPartDirect(String fileUrl, File merged, File progressFile,
                                       long start, long end,
                                       AtomicLong fileDownloaded, AtomicLong overallDownloaded,
                                       long overallTotal, long[] reportState) {
        long partLen = end - start + 1;
        int attempts = 0;
        while (attempts < 5) {
            if (isPaused || isCancelled) return false;
            long existing = Math.min(readProgress(progressFile), partLen);
            if (existing == partLen) return true;

            HttpURLConnection conn = null;
            long writtenThisAttempt = 0;
            try {
                conn = (HttpURLConnection) new URL(fileUrl).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", ManifestManager.getUserAgent());
                conn.setRequestProperty("Range", "bytes=" + (start + existing) + "-" + end);
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw new IllegalStateException(
                            "Servidor nao aceitou Range para a parte (HTTP " + code + ")");
                }
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), IO_BUFFER);
                     RandomAccessFile raf = new RandomAccessFile(merged, "rw")) {
                    raf.seek(start + existing);
                    byte[] buffer = new byte[IO_BUFFER];
                    long sinceProgressSave = 0;
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (isPaused || isCancelled || pauseIfWifiLost()) {
                            writeProgress(progressFile, existing + writtenThisAttempt);
                            return false;
                        }
                        // Nunca escreve alem do fim da faixa da parte.
                        long room = partLen - existing - writtenThisAttempt;
                        if (room <= 0) break;
                        int toWrite = (int) Math.min(read, room);
                        raf.write(buffer, 0, toWrite);
                        writtenThisAttempt += toWrite;
                        fileDownloaded.addAndGet(toWrite);
                        overallDownloaded.addAndGet(toWrite);
                        sinceProgressSave += toWrite;
                        if (sinceProgressSave >= 8 * 1024 * 1024L) {
                            writeProgress(progressFile, existing + writtenThisAttempt);
                            sinceProgressSave = 0;
                        }
                        reportParallelProgress(overallDownloaded, overallTotal, reportState, false);
                        if (toWrite < read) break;
                    }
                }
                long nowHave = existing + writtenThisAttempt;
                writeProgress(progressFile, nowHave);
                if (nowHave != partLen) {
                    attempts++;
                    Log.w(TAG, "Parte direta incompleta: esperado " + partLen
                            + ", obtido " + nowHave);
                    if (attempts >= 5) return false;
                    Thread.sleep(Math.min(8000L, 1000L << attempts));
                    continue;
                }
                return true;
            } catch (Exception e) {
                writeProgress(progressFile, Math.min(partLen, existing + writtenThisAttempt));
                Log.e(TAG, "Erro no download direto da parte", e);
                attempts++;
                if (attempts >= 5) return false;
                try {
                    Thread.sleep(Math.min(8000L, 1000L << attempts));
                } catch (InterruptedException ignored) {}
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return false;
    }

    /** Parte legada (arquivo separado, versoes antigas): retomada e
     *  5 tentativas, buffer de 256 KB. */
    private boolean downloadPart(String fileUrl, File partFile, long start, long end,
                                 AtomicLong fileDownloaded, AtomicLong overallDownloaded,
                                 long overallTotal, long[] reportState) {
        long partLen = end - start + 1;
        int attempts = 0;
        while (attempts < 5) {
            if (isPaused || isCancelled) return false;
            long existing = partFile.exists() ? partFile.length() : 0;
            if (existing > partLen) {
                fileDownloaded.addAndGet(-existing);
                overallDownloaded.addAndGet(-existing);
                partFile.delete();
                existing = 0;
            }
            if (existing == partLen) return true;

            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(fileUrl).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", ManifestManager.getUserAgent());
                conn.setRequestProperty("Range", "bytes=" + (start + existing) + "-" + end);
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw new IllegalStateException(
                            "Servidor nao aceitou Range para a parte (HTTP " + code + ")");
                }
                try (InputStream in = new BufferedInputStream(conn.getInputStream(), IO_BUFFER);
                     OutputStream out = new java.io.BufferedOutputStream(
                             new FileOutputStream(partFile, true), IO_BUFFER)) {
                    byte[] buffer = new byte[IO_BUFFER];
                    long written = existing;
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (isPaused || isCancelled || pauseIfWifiLost()) return false;
                        long room = partLen - written;
                        if (room <= 0) break;
                        int toWrite = (int) Math.min(read, room);
                        out.write(buffer, 0, toWrite);
                        written += toWrite;
                        fileDownloaded.addAndGet(toWrite);
                        overallDownloaded.addAndGet(toWrite);
                        reportParallelProgress(overallDownloaded, overallTotal, reportState, false);
                        if (toWrite < read) break;
                    }
                    out.flush();
                }
                if (partFile.length() != partLen) {
                    attempts++;
                    if (attempts >= 5) return false;
                    Thread.sleep(Math.min(8000L, 1000L << attempts));
                    continue;
                }
                return true;
            } catch (Exception e) {
                Log.e(TAG, "Erro no download da parte " + partFile.getName(), e);
                attempts++;
                if (attempts >= 5) return false;
                try {
                    Thread.sleep(Math.min(8000L, 1000L << attempts));
                } catch (InterruptedException ignored) {}
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return false;
    }

    /** Junta partes LEGADAS com FileChannel.transferTo (copia no kernel,
     *  sem buffer na RAM). Download novo nem passa por aqui. */
    private boolean mergeParts(LauncherManifest.DataFile df, File tmpDir, int partCount, long totalSize) {
        File merged = new File(tmpDir, df.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(merged, false);
             FileChannel outChannel = out.getChannel()) {
            for (int i = 0; i < partCount; i++) {
                File part = partFileFor(tmpDir, df.getName(), i);
                if (!part.exists()) {
                    Log.e(TAG, "Parte ausente na juncao: " + part.getName());
                    return false;
                }
                try (FileInputStream in = new FileInputStream(part);
                     FileChannel inChannel = in.getChannel()) {
                    long size = inChannel.size();
                    long moved = 0;
                    while (moved < size) {
                        if (isPaused || isCancelled) return false;
                        long n = inChannel.transferTo(moved, size - moved, outChannel);
                        if (n <= 0) throw new IOException("transferTo parou em " + moved);
                        moved += n;
                    }
                }
            }
            out.flush();
        } catch (Exception e) {
            Log.e(TAG, "Erro ao juntar as partes do download", e);
            return false;
        }
        if (merged.length() != totalSize) {
            Log.e(TAG, "Tamanho apos a juncao: esperado " + totalSize
                    + ", obtido " + merged.length());
            return false;
        }
        deletePartFiles(tmpDir, df.getName());
        return true;
    }

    /** Relatório de progresso agregado do download paralelo (no máximo a
     *  cada 250 ms; state[0] = última atualização, state[1] = bytes então). */
    private void reportParallelProgress(AtomicLong overallDownloaded, long overallTotal,
                                        long[] state, boolean force) {
        synchronized (state) {
            long now = System.currentTimeMillis();
            if (!force && now - state[0] < 250) return;
            long downloaded = overallDownloaded.get();
            long delta = downloaded - state[1];
            long elapsed = now - state[0];
            double speed = elapsed > 0 ? (delta * 1000.0) / elapsed : 0;
            long remaining = Math.max(0, overallTotal - downloaded);
            long eta = speed > 0 ? (long) (remaining / speed) : 0;
            int percent = overallTotal > 0 ? (int) ((downloaded * 100) / overallTotal) : 0;
            if (percent > 100) percent = 100;
            updateProgress(DownloadStep.DOWNLOADING, downloaded, overallTotal,
                    percent, speed, eta, "Baixando dados do jogo...");
            state[0] = now;
            state[1] = downloaded;
        }
    }

    /**
     * Download de UMA conexão só (código original da v1.2, sem mudanças de
     * comportamento): retomada por Range, 3 tentativas, verificação de
     * tamanho. Usado quando o servidor não aceita Range, quando o arquivo
     * já tem um .part de uma conexão só, ou se o paralelo falhar.
     * Retorna false se pausado, cancelado ou se falhar (o erro já foi
     * avisado com dispatchError).
     */
    private boolean downloadFileSingle(LauncherManifest.DataFile df, String baseUrl, File tmpDir,
                                       AtomicLong overallDownloaded, long overallTotal) {
        File partFile = new File(tmpDir, df.getName() + ".part");
        long totalForProgress = overallTotal;
        int retries = 0;
        boolean downloadSuccess = false;

        while (!downloadSuccess && retries < 3) {
            if (isCancelled || isPaused) return false;

            long existingBytes = partFile.exists() ? partFile.length() : 0;
            if (df.getSize() > 0 && existingBytes > df.getSize()) {
                partFile.delete();
                existingBytes = 0;
            }
            // Ciclo seguinte: .part ja completo (app morto antes do
            // rename) nao pode pedir Range alem do fim do arquivo:
            // o servidor responde 416, as 3 tentativas falham e o
            // jogador fica em loop de erro com o pacote inteiro no
            // disco. Completo = sucesso; o SHA-256 e conferido pelo
            // pipeline logo depois, antes do rename.
            if (df.getSize() > 0 && existingBytes == df.getSize()) {
                return true;
            }

            HttpURLConnection conn = null;
            try {
                String fileUrl = baseUrl + df.getName();
                URL url = new URL(fileUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                // 30 s de leitura: o espelho do archive.org trava por mais de
                // 15 s quando está lento, e cada timeout matava o download.
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", ManifestManager.getUserAgent());

                if (existingBytes > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                }

                int code = conn.getResponseCode();
                boolean append = false;
                long fileTargetLength = df.getSize();

                if (code == HttpURLConnection.HTTP_PARTIAL) {
                    append = true;
                    String contentRange = conn.getHeaderField("Content-Range");
                    if (contentRange != null && contentRange.contains("/")) {
                        try {
                            long totalFromRange = Long.parseLong(contentRange.substring(contentRange.lastIndexOf('/') + 1).trim());
                            if (totalFromRange > 0) fileTargetLength = totalFromRange;
                        } catch (Exception ignored) {}
                    }
                } else if (code == HttpURLConnection.HTTP_OK) {
                    append = false;
                    // O servidor ignorou o Range: o .part será reescrito do
                    // zero, então tira os bytes antigos da contagem total.
                    if (existingBytes > 0) {
                        overallDownloaded.addAndGet(-existingBytes);
                    }
                    existingBytes = 0;
                    long cl = conn.getContentLength();
                    if (cl > 0) fileTargetLength = cl;
                } else {
                    throw new IllegalStateException("HTTP error " + code + " on " + fileUrl);
                }

                if (df.getSize() <= 0 && fileTargetLength > 0) {
                    df.setSize(fileTargetLength);
                    totalForProgress = fileTargetLength;
                }

                try (InputStream in = new BufferedInputStream(conn.getInputStream(), IO_BUFFER);
                     OutputStream out = new FileOutputStream(partFile, append)) {

                    byte[] buffer = new byte[IO_BUFFER];
                    int read;
                    long lastUpdate = System.currentTimeMillis();
                    long bytesSinceLastUpdate = 0;

                    while ((read = in.read(buffer)) != -1) {
                        if (isCancelled) return false;
                        if (isPaused || pauseIfWifiLost()) return false;

                        out.write(buffer, 0, read);
                        existingBytes += read;
                        overallDownloaded.addAndGet(read);
                        bytesSinceLastUpdate += read;

                        long now = System.currentTimeMillis();
                        if (now - lastUpdate >= 250) {
                            double speed = (bytesSinceLastUpdate * 1000.0) / (now - lastUpdate);
                            long downloaded = overallDownloaded.get();
                            long remainingBytes = Math.max(0, totalForProgress - downloaded);
                            long eta = speed > 0 ? (long) (remainingBytes / speed) : 0;
                            int percent = totalForProgress > 0 ? (int) ((downloaded * 100) / totalForProgress) : 0;
                            if (percent > 100) percent = 100;

                            updateProgress(DownloadStep.DOWNLOADING, downloaded, totalForProgress,
                                    percent, speed, eta, "Baixando dados do jogo...");
                            lastUpdate = now;
                            bytesSinceLastUpdate = 0;
                        }
                    }
                    out.flush();
                }

                // Verify size only if size > 0
                if (df.getSize() > 0 && partFile.length() != df.getSize()) {
                    retries++;
                    Log.w(TAG, "Size mismatch for " + df.getName() + ": expected " + df.getSize() + ", got " + partFile.length());
                    if (retries >= 3) {
                        dispatchError("O download não terminou direito. Confira sua internet e toque em Tentar de novo: continua de onde parou.");
                        return false;
                    }
                    Thread.sleep(1000 * retries);
                    continue;
                }

                downloadSuccess = true;
            } catch (Exception e) {
                Log.e(TAG, "Download error on " + df.getName(), e);
                retries++;
                if (retries >= 3) {
                    dispatchError("A conexão caiu durante o download. Confira sua internet e toque em Tentar de novo: continua de onde parou.");
                    return false;
                }
                try {
                    Thread.sleep(1000 * retries);
                } catch (InterruptedException ignored) {}
            } finally {
                if (conn != null) conn.disconnect();
            }
        }

        return downloadSuccess;
    }

    private void performExtraction(File gameDir, File tmpDir, List<LauncherManifest.DataFile> files, LauncherManifest.DataInfo dataInfo) {
        updateProgress(DownloadStep.EXTRACTING, currentProgress.totalBytes, currentProgress.totalBytes,
                100, 0, 0, "Instalando os arquivos do jogo...");

        for (LauncherManifest.DataFile df : files) {
            if (isCancelled || isPaused) return;

            File zipFile = new File(tmpDir, df.getName());
            if (!zipFile.exists()) {
                dispatchError("O pacote baixado sumiu do celular. Toque em Tentar de novo para baixar e instalar.");
                return;
            }

            try {
                boolean extracted;
                if (isSevenZFile(df.getName())) {
                    extracted = extractSevenZCompletely(zipFile, gameDir, dataInfo.getExtractedSize());
                } else {
                    extracted = extractZipCompletely(zipFile, gameDir, dataInfo.getExtractedSize());
                }
                if (!extracted) {
                    // Pausa/cancelamento no meio da extração: NÃO apaga o zip
                    // e NÃO mostra erro. O zip fica guardado e, na retomada,
                    // o download é pulado (o zip já está completo) e a
                    // extração recomeça — sem baixar 1,7 GB outra vez.
                    return;
                }
            } catch (Exception e) {
                extractionFailures++;
                Log.e(TAG_EXTRACT, "Extraction failed (attempt " + extractionFailures + "): " + e.getMessage(), e);
                dispatchError("Não deu para instalar os arquivos do jogo. Confira o espaço livre e toque em Tentar de novo: o pacote baixado ficou guardado, não baixa de novo.");
                return;
            }
        }

        extractionFailures = 0;

        // Ciclo2: conferir COMPLETE ANTES de apagar o pacote. Se nao
        // completou, o download fica guardado p/ tentar de novo sem baixar.
        MainActivity.GameDataStatus finalStatus = MainActivity.evaluateGameDataStatus(this);
        if (finalStatus != MainActivity.GameDataStatus.COMPLETE) {
            dispatchError("A instalação não completou, mas o pacote ficou guardado: toque em Tentar de novo que continua sem baixar nada.");
            return;
        }

        // COMPLETE confirmado: agora sim apaga zip(s) e .nexus_tmp
        try {
            for (LauncherManifest.DataFile df : files) {
                File f = new File(tmpDir, df.getName());
                if (f.exists()) f.delete();
                File part = new File(tmpDir, df.getName() + ".part");
                if (part.exists()) part.delete();
                deletePartFiles(tmpDir, df.getName());
            }
            tmpDir.delete();
        } catch (Exception ignored) {}

        // V1.15: extracao (re)instalou o gta3.img original; aplica o
        // patch de veiculos brasileiros antes de dizer que concluiu.
        applyVehiclePatch(gameDir);
        dispatchComplete();
    }

    /** Marca a instalação como concluída (progresso 100%, notificação e
     *  aviso aos listeners). Usado tanto no fim da extração quanto no
     *  atalho de "dados já instalados" no início do pipeline. */
    private void dispatchComplete() {
        updateProgress(DownloadStep.COMPLETED, currentProgress.totalBytes, currentProgress.totalBytes,
                100, 0, 0, "Instalação dos dados do jogo concluída com sucesso");

        showCompletionNotification();

        mainHandler.post(() -> {
            synchronized (lock) {
                for (DownloadListener l : new ArrayList<>(listeners)) {
                    l.onComplete();
                }
            }
        });
    }

    /** Extrai um ZIP por completo. Devolve false quando a extração foi
     *  interrompida por pausa/cancelamento (o zip fica guardado para a
     *  retomada) e true quando terminou; erro continua sendo exceção. */
    private boolean extractZipCompletely(File zipFile, File targetDir, long expectedExtractedSize) throws Exception {
        ZipFile zf = null;
        try {
            zf = new ZipFile(zipFile);
            int totalZipEntries = zf.size();
            int totalZipFileEntries = 0;
            long totalUncompressedBytesInZip = 0;

            // Pre-scan: count file entries, sum uncompressed bytes, and detect wrapper folder rule
            Set<String> topLevelNames = new HashSet<>();
            Enumeration<? extends ZipEntry> enScan = zf.entries();
            while (enScan.hasMoreElements()) {
                ZipEntry entry = enScan.nextElement();
                if (!entry.isDirectory()) {
                    totalZipFileEntries++;
                    long sz = entry.getSize();
                    if (sz > 0) totalUncompressedBytesInZip += sz;
                }
                String name = entry.getName().replace('\\', '/');
                while (name.startsWith("/")) name = name.substring(1);
                if (!name.isEmpty()) {
                    int slash = name.indexOf('/');
                    String top = (slash != -1) ? name.substring(0, slash) : name;
                    topLevelNames.add(top);
                }
            }

            // Wrapper-folder rule: only if EVERY entry shares one single top-level folder
            // AND none of the top-level names is anim, data, models, texdb, SAMP, CINFO.BIN or stream.ini, strip that wrapper folder.
            String wrapperPrefix = "";
            if (topLevelNames.size() == 1) {
                String singleTop = topLevelNames.iterator().next();
                String singleTopLower = singleTop.toLowerCase(Locale.US);
                Set<String> standardNames = new HashSet<>();
                standardNames.add("anim");
                standardNames.add("data");
                standardNames.add("models");
                standardNames.add("texdb");
                standardNames.add("samp");
                standardNames.add("cinfo.bin");
                standardNames.add("stream.ini");

                if (!standardNames.contains(singleTopLower)) {
                    wrapperPrefix = singleTop + "/";
                    Log.i(TAG_EXTRACT, "Wrapper folder detected and stripped: " + singleTop);
                } else {
                    Log.i(TAG_EXTRACT, "No wrapper folder stripped (single top-level is standard: " + singleTop + ")");
                }
            } else {
                Log.i(TAG_EXTRACT, "No wrapper folder stripped (multiple top-level items: " + topLevelNames.size() + ")");
            }

            String targetCanonical = targetDir.getCanonicalPath();
            int extractedFilesCount = 0;
            long totalBytesExtracted = 0;
            boolean foundSettingsIni = false;
            String settingsIniPath = "";
            long settingsIniSize = 0;

            long totalTargetBytes = totalUncompressedBytesInZip > 0 ? totalUncompressedBytesInZip : expectedExtractedSize;
            long lastExtractProgressMs = 0;

            Enumeration<? extends ZipEntry> enExtract = zf.entries();
            byte[] buffer = new byte[IO_BUFFER];

            while (enExtract.hasMoreElements()) {
                if (isCancelled || isPaused) return false;

                ZipEntry entry = enExtract.nextElement();
                String rawName = entry.getName().replace('\\', '/');
                while (rawName.startsWith("/")) rawName = rawName.substring(1);

                if (wrapperPrefix.length() > 0) {
                    if (rawName.equals(wrapperPrefix) || rawName.equals(wrapperPrefix.substring(0, wrapperPrefix.length() - 1))) {
                        // Skip the wrapper folder entry itself
                        continue;
                    }
                    if (rawName.startsWith(wrapperPrefix)) {
                        rawName = rawName.substring(wrapperPrefix.length());
                    }
                }

                if (rawName.isEmpty()) continue;

                File targetFile = new File(targetDir, rawName);
                String destCanonical = targetFile.getCanonicalPath();

                // Zip-slip protection: reject any entry whose resolved path leaves the target directory
                if (!destCanonical.startsWith(targetCanonical + File.separator) && !destCanonical.equals(targetCanonical)) {
                    throw new SecurityException("Zip slip detected in entry: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    targetFile.mkdirs();
                } else {
                    File parent = targetFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }

                    // Write each file to a temporary name in the same folder (.nexus_new)
                    File tmpNewFile = new File(parent, targetFile.getName() + ".nexus_new");
                    if (tmpNewFile.exists()) tmpNewFile.delete();

                    CRC32 crc32 = new CRC32();
                    long bytesWritten = 0;

                    try (InputStream is = zf.getInputStream(entry);
                         OutputStream os = new FileOutputStream(tmpNewFile)) {

                        int read;
                        while ((read = is.read(buffer)) != -1) {
                            if (isCancelled || isPaused) {
                                tmpNewFile.delete();
                                return false;
                            }
                            os.write(buffer, 0, read);
                            crc32.update(buffer, 0, read);
                            bytesWritten += read;
                            totalBytesExtracted += read;

                            long nowMs = System.currentTimeMillis();
                            if (totalTargetBytes > 0 && nowMs - lastExtractProgressMs >= 250) {
                                lastExtractProgressMs = nowMs;
                                int percent = (int) ((totalBytesExtracted * 100) / totalTargetBytes);
                                if (percent > 100) percent = 100;
                                updateProgress(DownloadStep.EXTRACTING, totalBytesExtracted, totalTargetBytes,
                                        percent, 0, 0, "Extraindo: " + rawName);
                            }
                        }
                        os.flush();
                    }

                    // Integrity check: compare size
                    long expectedSize = entry.getSize();
                    if (expectedSize >= 0 && bytesWritten != expectedSize) {
                        tmpNewFile.delete();
                        throw new IOException("Size mismatch for " + entry.getName() + ": expected " + expectedSize + ", wrote " + bytesWritten);
                    }

                    // Integrity check: compare CRC32
                    long expectedCrc = entry.getCrc();
                    if (expectedCrc != -1 && crc32.getValue() != expectedCrc) {
                        tmpNewFile.delete();
                        throw new IOException("CRC32 mismatch for " + entry.getName() + ": expected " + expectedCrc + ", got " + crc32.getValue());
                    }

                    // Overwrite final destination file
                    if (targetFile.exists()) {
                        targetFile.delete();
                    }
                    if (!tmpNewFile.renameTo(targetFile)) {
                        // Fallback copy + delete if atomic rename fails
                        try (InputStream in = new FileInputStream(tmpNewFile);
                             OutputStream out = new FileOutputStream(targetFile)) {
                            int r;
                            while ((r = in.read(buffer)) != -1) {
                                out.write(buffer, 0, r);
                            }
                            out.flush();
                        }
                        tmpNewFile.delete();
                    }

                    extractedFilesCount++;

                    // Check settings.ini
                    if (rawName.equalsIgnoreCase("SAMP/settings.ini") || rawName.equalsIgnoreCase("SAMP\\settings.ini")) {
                        foundSettingsIni = true;
                        settingsIniPath = targetFile.getAbsolutePath();
                        settingsIniSize = bytesWritten;
                    }
                }
            }

            // Assert that the number of extracted file entries equals the number of file entries in the zip
            if (extractedFilesCount != totalZipFileEntries) {
                throw new IOException("Extracted file count mismatch: expected " + totalZipFileEntries + ", extracted " + extractedFilesCount);
            }

            // Log with tag DATA_EXTRACT
            Log.i(TAG_EXTRACT, "Extraction completed successfully: total entries=" + totalZipEntries +
                    ", files extracted=" + extractedFilesCount + ", total bytes=" + totalBytesExtracted);

            if (foundSettingsIni) {
                Log.i(TAG_EXTRACT, "settings.ini extracted: " + settingsIniPath + " " + settingsIniSize);
            } else {
                Log.w(TAG_EXTRACT, "WARNING: Zip has no SAMP/settings.ini!");
            }

        } finally {
            if (zf != null) {
                try {
                    zf.close();
                } catch (Exception ignored) {}
            }
        }
        return true;
    }

    private static boolean isSevenZFile(String name) {
        return name != null && name.toLowerCase(Locale.US).endsWith(".7z");
    }

    /**
     * Extrai um pacote .7z em duas etapas:
     *  1) extrai o .7z para o diretório do jogo (só os arquivos .obb; entradas
     *     .apk são ignoradas e nunca escritas no disco);
     *  2) extrai cada .obb encontrado como ZIP para o diretório do jogo, em
     *     ordem alfabética (main antes de patch, pois o patch sobrescreve
     *     arquivos do principal), apagando cada OBB logo após extrair.
     *
     * Diferenças em relação ao extractZipCompletely (adaptadas e documentadas):
     *  - Não há contagem prévia de entradas para conferir no final: o .7z é
     *    lido em streaming (getNextEntry) e a verificação é feita por entrada
     *    (tamanho + CRC32), não por contagem total. A contagem total é
     *    verificada na etapa 2, dentro de cada extractZipCompletely do OBB.
     *  - A pasta-container do pacote ("com.rockstargames.gtasa/") é removida
     *    para os OBBs caírem direto no diretório do jogo. No ZIP, a regra da
     *    pasta embrulho só se aplica quando há UM único item no topo — aqui a
     *    remoção é explícita e só vale para esse nome conhecido.
     *  - O arquivo .7z é apagado logo após a etapa 1 para liberar 1,7 GB
     *    antes da etapa 2 (pico de disco). Consequência: se a extração falhar
     *    depois disso, a tentativa de recuperação 1 (re-extrair sem baixar)
     *    não encontra o .7z e o download recomeça do zero — falha rara, pois
     *    os arquivos já passaram na verificação de SHA-256 e CRC32.
     *  - Devolve false quando a extração foi interrompida por
     *    pausa/cancelamento (igual ao extractZipCompletely) e true no fim.
     */
    private boolean extractSevenZCompletely(File sevenZFile, File targetDir, long expectedExtractedSize) throws Exception {
        List<File> obbFiles = new ArrayList<>();
        long sevenZSize = sevenZFile.length();
        long totalBytesExtracted = 0;
        long lastProgressUpdate = 0;
        String targetCanonical = targetDir.getCanonicalPath();

        SevenZFile szf = null;
        try {
            szf = new SevenZFile(sevenZFile);
            SevenZArchiveEntry entry;
            byte[] buffer = new byte[IO_BUFFER];

            while ((entry = szf.getNextEntry()) != null) {
                if (isCancelled || isPaused) return false;

                String rawName = entry.getName().replace('\\', '/');
                while (rawName.startsWith("/")) rawName = rawName.substring(1);
                if (rawName.isEmpty()) continue;

                String lowerName = rawName.toLowerCase(Locale.US);

                // APKs do pacote nunca são extraídos nem instalados
                if (lowerName.endsWith(".apk")) {
                    Log.w(TAG_EXTRACT, "Ignorando APK dentro do .7z (nunca instalado): " + rawName);
                    continue;
                }

                if (entry.isDirectory()) {
                    continue; // pastas são criadas sob demanda ao escrever os arquivos
                }

                // Remove a pasta-container do pacote para os OBBs caírem
                // direto no diretório do jogo.
                String targetName = rawName;
                int slash = targetName.indexOf('/');
                if (slash != -1 && targetName.substring(0, slash).equalsIgnoreCase("com.rockstargames.gtasa")) {
                    targetName = targetName.substring(slash + 1);
                }
                if (targetName.isEmpty()) continue;

                File targetFile = new File(targetDir, targetName);
                String destCanonical = targetFile.getCanonicalPath();

                // Proteção contra zip-slip (mesma regra do extractZipCompletely)
                if (!destCanonical.startsWith(targetCanonical + File.separator) && !destCanonical.equals(targetCanonical)) {
                    throw new SecurityException("Zip slip detectado no .7z: " + entry.getName());
                }

                File parent = targetFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }

                // Escreve em arquivo temporário (.nexus_new) e renomeia no fim,
                // igual ao extractZipCompletely.
                File tmpNewFile = new File(parent, targetFile.getName() + ".nexus_new");
                if (tmpNewFile.exists()) tmpNewFile.delete();

                CRC32 crc32 = new CRC32();
                long bytesWritten = 0;

                try (OutputStream os = new FileOutputStream(tmpNewFile)) {
                    int read;
                    while ((read = szf.read(buffer)) != -1) {
                        if (isCancelled || isPaused) {
                            tmpNewFile.delete();
                            return false;
                        }
                        os.write(buffer, 0, read);
                        crc32.update(buffer, 0, read);
                        bytesWritten += read;
                        totalBytesExtracted += read;

                        long now = System.currentTimeMillis();
                        if (sevenZSize > 0 && now - lastProgressUpdate >= 250) {
                            int percent = (int) ((totalBytesExtracted * 100) / sevenZSize);
                            if (percent > 100) percent = 100;
                            updateProgress(DownloadStep.EXTRACTING, totalBytesExtracted, sevenZSize,
                                    percent, 0, 0, "Extraindo pacote: " + targetName);
                            lastProgressUpdate = now;
                        }
                    }
                    os.flush();
                }

                // Integridade: confere o tamanho da entrada
                long expectedSize = entry.getSize();
                if (expectedSize >= 0 && bytesWritten != expectedSize) {
                    tmpNewFile.delete();
                    throw new IOException("Size mismatch no .7z para " + entry.getName() + ": esperado " + expectedSize + ", escrito " + bytesWritten);
                }

                // Integridade: confere o CRC32 da entrada (quando o .7z traz CRC)
                if (entry.getHasCrc()) {
                    long expectedCrc = entry.getCrcValue();
                    if (crc32.getValue() != expectedCrc) {
                        tmpNewFile.delete();
                        throw new IOException("CRC32 mismatch no .7z para " + entry.getName() + ": esperado " + expectedCrc + ", obtido " + crc32.getValue());
                    }
                }

                if (targetFile.exists()) {
                    targetFile.delete();
                }
                if (!tmpNewFile.renameTo(targetFile)) {
                    // Fallback: copia e apaga, se a renomeação falhar
                    try (InputStream in = new FileInputStream(tmpNewFile);
                         OutputStream out = new FileOutputStream(targetFile)) {
                        int r;
                        while ((r = in.read(buffer)) != -1) {
                            out.write(buffer, 0, r);
                        }
                        out.flush();
                    }
                    tmpNewFile.delete();
                }

                if (lowerName.endsWith(".obb")) {
                    obbFiles.add(targetFile);
                }
            }
        } finally {
            if (szf != null) {
                try {
                    szf.close();
                } catch (Exception ignored) {}
            }
        }

        Log.i(TAG_EXTRACT, "Extração do .7z concluída: " + obbFiles.size() + " OBB(s), " + totalBytesExtracted + " bytes");

        // Ciclo2: NAO apagar o .7z aqui. Pausar/errar na etapa 2 nao pode
        // custar baixar 1,7 GB de novo; o pacote so sai apos status COMPLETE
        // em performExtraction.

        if (obbFiles.isEmpty()) {
            throw new IOException("Nenhum arquivo .obb encontrado dentro do pacote .7z");
        }

        // Ordem alfabética: "main..." antes de "patch..." — o patch precisa
        // ser extraído por último porque sobrescreve arquivos do principal.
        Collections.sort(obbFiles, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        for (File obb : obbFiles) {
            if (isCancelled || isPaused) return false;
            Log.i(TAG_EXTRACT, "Extraindo OBB: " + obb.getName());
            if (!extractZipCompletely(obb, targetDir, expectedExtractedSize)) return false;
            // Apaga o OBB logo após extrair para liberar espaço
            if (obb.exists()) obb.delete();
        }

        Log.i(TAG_EXTRACT, "Extração dos OBBs concluída");
        return true;
    }

    private long queryFileSize(String fileUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(fileUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", ManifestManager.getUserAgent());
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_OK) {
                return conn.getContentLength();
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return 0;
    }

    // Publico e estatico para o GameDataVerifier reutilizar o mesmo calculo
    // (o servico ja usava este metodo para conferir o .part baixado).
    public static boolean verifySha256(File file, String expectedSha256) {
        try (InputStream is = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[IO_BUFFER];
            int r;
            while ((r = is.read(buf)) != -1) {
                digest.update(buf, 0, r);
            }
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format(java.util.Locale.US, "%02x", b));
            }
            return sb.toString().equalsIgnoreCase(expectedSha256.trim());
        } catch (Exception e) {
            Log.e(TAG, "SHA256 check failed", e);
            return false;
        }
    }

    private void updateProgress(DownloadStep step, long downloaded, long total, int percent,
                                double speed, long eta, String text) {
        // Ciclo seguinte: teto central 0-100 (retomada com bytes ja
        // contados podia passar de 100 na tela, ex.: .part maior que
        // o total do manifest).
        if (percent < 0) percent = 0;
        if (percent > 100) percent = 100;
        synchronized (lock) {
            currentProgress.step = step;
            currentProgress.bytesDownloaded = downloaded;
            currentProgress.totalBytes = total;
            currentProgress.percent = percent;
            currentProgress.speedBytesPerSec = speed;
            currentProgress.etaSeconds = eta;
            currentProgress.statusText = text;
        }

        updateNotification(text, percent);

        mainHandler.post(() -> {
            synchronized (lock) {
                for (DownloadListener l : new ArrayList<>(listeners)) {
                    l.onProgress(currentProgress);
                }
            }
        });
    }

    private void dispatchError(String errorMessage) {
        synchronized (lock) {
            currentProgress.step = DownloadStep.ERROR;
            currentProgress.errorMessage = errorMessage;
            currentProgress.statusText = errorMessage;
        }

        // Ciclo2: notificacao de erro nao fica ongoing (indispensavel)
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID,
                    buildNotification("Erro: " + errorMessage, 0, false));
        }

        mainHandler.post(() -> {
            synchronized (lock) {
                for (DownloadListener l : new ArrayList<>(listeners)) {
                    l.onError(errorMessage);
                }
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Download dos dados do jogo",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Notificação de progresso do download e da instalação dos dados do jogo");
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private void startForegroundNotification(String text, int progress) {
        Notification notification = buildNotification(text, progress);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(String text, int progress) {
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(text, progress));
        }
    }

    private void showCompletionNotification() {
        if (notificationManager != null) {
            Intent intent = new Intent(this, DataDownloadActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);

            Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("Dados do jogo Nexus")
                    .setContentText("Instalação dos dados do jogo concluída com sucesso.")
                    .setSmallIcon(R.drawable.ic_baseline_notifications_24)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();

            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(String text, int progress) {
        return buildNotification(text, progress, true);
    }

    private Notification buildNotification(String text, int progress, boolean ongoing) {
        Intent intent = new Intent(this, DataDownloadActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Baixando dados do jogo Nexus")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_baseline_notifications_24)
                .setProgress(100, Math.max(0, Math.min(100, progress)), progress == 0)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setContentIntent(pi)
                .build();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        downloadExecutor.shutdownNow();
    }
}
