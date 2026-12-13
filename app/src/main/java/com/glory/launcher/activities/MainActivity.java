package com.glory.launcher.activities;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.glory.Config;
import com.glory.Utils;
import com.glory.launcher.dialogs.DiagDialog;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import com.glory.game.BuildConfig;
import com.glory.game.R;
import com.glory.launcher.network.Links;
import com.glory.launcher.network.SampQuery;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.Preferences;
import com.glory.launcher.dialogs.WhatsNewDialog;
import com.glory.launcher.network.model.LauncherManifest;
import com.glory.launcher.util.DiscordHelper;
import com.glory.launcher.util.GameLaunchHelper;
import com.glory.launcher.util.LauncherExtras;
import com.glory.launcher.util.NicknameHelper;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import es.dmoral.toasty.Toasty;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    public enum GameDataStatus {
        COMPLETE,
        INCOMPLETE,
        MISSING,
        // v1.17: sem permissao de acesso a todos os arquivos, os dados
        // podem estar inteiros no celular e mesmo assim invisiveis para
        // o launcher. Isso NUNCA e "baixar de novo": e pedir a permissao.
        NO_PERMISSION
    }

    private TextView tvNickname;
    private View layoutNickname;
    private ImageButton btnEditNickname;
    private View btnSettings;

    // Social Rail (so o Discord oficial)
    private ImageButton btnSocialDiscord;

    // Cartao do servidor + versao
    private View cardServer;
    private TextView tvServerStatus;
    private TextView tvServerPlayers;
    private TextView tvHomeVersion;
    private final ExecutorService serverCheckExecutor = Executors.newSingleThreadExecutor();

    // Data Status Card
    private View cardGameData;
    private ImageView ivStatusIcon;
    private TextView tvStatusDesc;
    private Button btnDownloadData;
    private Button btnVerifyFiles;

    // Primary Action
    private View btnPlay;

    // L2: botoes Discord / Guia / Novidades
    private View btnDiscord;
    private View btnGuide;
    private View btnNews;
    // v1.21: chamar um amigo + aviso de atualizacao (sem travar)
    private View btnShareFriend;
    // v1.22 L2: print + compartilhar com 1 toque
    private View btnScreenshot;
    private View bannerUpdate;
    private TextView tvUpdateTitle;
    private View btnUpdateClose;
    private String updateApkUrl = "";
    private int dismissedUpdateCode = 0;

    private boolean doubleBackToExitPressedOnce = false;
    private final Handler handler = new Handler();
    private final ExecutorService dataCheckExecutor = Executors.newSingleThreadExecutor();
    private volatile GameDataStatus cachedStatus = GameDataStatus.MISSING;
    private volatile boolean cachedIsInterrupted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupClickListeners();
        showGuideIfFirstTime();
        handleShortcutIntent(getIntent());

        // Request storage permission if needed
        checkStoragePermission();
    }

    // v1.22 L4: atalho "Entrar no Nexus" (segurar o icone do app).
    // Dispara o MESMO fluxo do botao JOGAR (onPlayClicked ->
    // GameLaunchHelper), com todas as verificacoes de permissao,
    // dados e nickname. Na primeira abertura o guia vem antes.
    private void handleShortcutIntent(Intent intent) {
        if (intent == null || !"com.nexus.launcher.PLAY_NOW".equals(intent.getAction())) return;
        setIntent(new Intent());
        if (!Preferences.getBoolean(this, Preferences.GUIDE_SEEN)) return;
        handler.postDelayed(this::onPlayClicked, 600);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShortcutIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v1.22 L1: reaplica o teto de FPS conforme a bateria atual
        LauncherExtras.applyFpsCap(this);
        refreshNickname();
        refreshGameDataStatusAsync();
        refreshServerStatusAsync();
        checkManifestAndUpdate();
    }

    private void initViews() {
        tvNickname = findViewById(R.id.tv_nickname);
        layoutNickname = findViewById(R.id.layout_nickname);
        btnEditNickname = findViewById(R.id.btn_edit_nickname);
        btnSettings = findViewById(R.id.btn_settings);

        btnSocialDiscord = findViewById(R.id.btn_social_discord);
        cardServer = findViewById(R.id.card_server);
        tvServerStatus = findViewById(R.id.tv_server_status);
        tvServerPlayers = findViewById(R.id.tv_server_players);
        tvHomeVersion = findViewById(R.id.tv_home_version);
        if (tvHomeVersion != null) {
            tvHomeVersion.setText("Nexus RP • v" + BuildConfig.VERSION_NAME);
        }

        cardGameData = findViewById(R.id.card_game_data);
        ivStatusIcon = findViewById(R.id.iv_status_icon);
        tvStatusDesc = findViewById(R.id.tv_status_desc);
        btnDownloadData = findViewById(R.id.btn_download_data);
        btnVerifyFiles = findViewById(R.id.btn_verify_files);

        btnPlay = findViewById(R.id.btn_play);
        btnDiscord = findViewById(R.id.btn_discord);
        btnGuide = findViewById(R.id.btn_guide);
        btnNews = findViewById(R.id.btn_news);
        btnShareFriend = findViewById(R.id.btn_share_friend);
        btnScreenshot = findViewById(R.id.btn_screenshot);
        bannerUpdate = findViewById(R.id.banner_update);
        tvUpdateTitle = findViewById(R.id.tv_update_title);
        btnUpdateClose = findViewById(R.id.btn_update_close);
    }

    private void setupClickListeners() {
        // Nickname Edit
        View.OnClickListener editNickListener = v -> {
            NicknameHelper.showEditNicknameDialog(MainActivity.this, newNickname -> {
                if (tvNickname != null) {
                    tvNickname.setText(newNickname);
                }
            });
        };
        if (layoutNickname != null) layoutNickname.setOnClickListener(editNickListener);
        if (btnEditNickname != null) btnEditNickname.setOnClickListener(editNickListener);

        // 3-second long press on status card / launcher top title opens DiagDialog
        View.OnTouchListener diagTouchListener = new View.OnTouchListener() {
            private final Handler diagHandler = new Handler(Looper.getMainLooper());
            private final Runnable diagRunnable = () -> {
                DiagDialog.show(MainActivity.this);
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    diagHandler.postDelayed(diagRunnable, 3000);
                } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    diagHandler.removeCallbacks(diagRunnable);
                }
                return false;
            }
        };
        if (cardGameData != null) cardGameData.setOnTouchListener(diagTouchListener);
        if (tvStatusDesc != null) tvStatusDesc.setOnTouchListener(diagTouchListener);

        // Settings / Menu Stub
        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> openSettings());
        }

        // Discord oficial (unico link social: antes 4 icones diferentes
        // abriam todos o mesmo Discord)
        if (btnSocialDiscord != null) {
            btnSocialDiscord.setOnClickListener(v -> DiscordHelper.openDiscord(MainActivity.this));
        }
        if (cardServer != null) {
            cardServer.setOnClickListener(v -> refreshServerStatusAsync());
        }

        // Game Data Download & Card Click
        View.OnClickListener downloadClickListener = v -> {
            // v1.17: sem permissao, o botao pede a permissao — nunca manda
            // baixar 1,7 GB por cima de dados que ja estao no celular.
            if (cachedStatus == GameDataStatus.NO_PERMISSION
                    || !Utils.hasStoragePermission(MainActivity.this)) {
                checkStoragePermission();
                return;
            }
            startActivity(new Intent(MainActivity.this, DataDownloadActivity.class));
        };
        if (btnDownloadData != null) {
            btnDownloadData.setOnClickListener(downloadClickListener);
        }

        // Ideia 1: botao "Verificar arquivos" — abre a tela que confere os
        // dados instalados e repara so o que faltar ou estragar.
        if (btnVerifyFiles != null) {
            btnVerifyFiles.setOnClickListener(v -> {
                startActivity(new Intent(MainActivity.this, VerifyRepairActivity.class));
            });
        }
        if (cardGameData != null) {
            cardGameData.setOnClickListener(v -> {
                if (cachedStatus == GameDataStatus.NO_PERMISSION) {
                    checkStoragePermission();
                } else if (cachedStatus == GameDataStatus.MISSING || cachedStatus == GameDataStatus.INCOMPLETE) {
                    startActivity(new Intent(MainActivity.this, DataDownloadActivity.class));
                }
            });
        }

        // Primary Play Button (uses shared GameLaunchHelper)
        if (btnPlay != null) {
            btnPlay.setOnClickListener(v -> onPlayClicked());
        }

        // L2: Discord / Guia / Novidades
        if (btnDiscord != null) {
            btnDiscord.setOnClickListener(v -> DiscordHelper.openDiscord(MainActivity.this));
        }
        if (btnGuide != null) {
            btnGuide.setOnClickListener(v -> startActivity(new Intent(MainActivity.this, GuideActivity.class)));
        }
        if (btnNews != null) {
            btnNews.setOnClickListener(v -> WhatsNewDialog.showFromCacheOrFetch(MainActivity.this));
        }
        // v1.21: chamar um amigo (compartilhar convite pronto)
        if (btnShareFriend != null) {
            btnShareFriend.setOnClickListener(v -> shareInvite());
        }
        // v1.22 L2: print da tela inicial + compartilhar
        if (btnScreenshot != null) {
            btnScreenshot.setOnClickListener(v -> LauncherExtras.captureAndShareScreenshot(MainActivity.this));
        }
        // v1.21: aviso de atualizacao — tocar baixa, X fecha. Nunca trava.
        if (bannerUpdate != null) {
            bannerUpdate.setOnClickListener(v -> openUrl(updateApkUrl));
        }
        if (btnUpdateClose != null) {
            btnUpdateClose.setOnClickListener(v -> {
                dismissedUpdateCode = pendingUpdateCode;
                if (bannerUpdate != null) bannerUpdate.setVisibility(View.GONE);
            });
        }
    }

    private int pendingUpdateCode = 0;

    // v1.21: convite pronto para mandar para um amigo (WhatsApp etc.).
    // Link do launcher = release da versao instalada (mesmo padrao do
    // manifest.json: .../releases/download/vX.Y/nexus-X.Y.apk).
    private void shareInvite() {
        String launcherUrl = "https://github.com/Nexusrp-alt/launcher/releases/download/v"
                + BuildConfig.VERSION_NAME + "/nexus-" + BuildConfig.VERSION_NAME + ".apk";
        String message = "Vem jogar Nexus RP comigo! É GTA San Andreas online, "
                + "roleplay brasileiro no celular.\n\n"
                + "1) Baixa o launcher Nexus v" + BuildConfig.VERSION_NAME + ":\n"
                + launcherUrl + "\n"
                + "2) Abre Arquivos > Downloads, toca no APK e toca em Instalar "
                + "(não precisa desinstalar nada).\n"
                + "3) Abre o Nexus, baixa os dados do jogo no Wi-Fi e aperta JOGAR.\n\n"
                + "Servidor: " + Links.SERVER_IP + ":" + Links.SERVER_PORT + "\n"
                + "Discord do Nexus RP: " + Config.DS_LINK;
        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Nexus RP — vem jogar comigo");
            shareIntent.putExtra(Intent.EXTRA_TEXT, message);
            startActivity(Intent.createChooser(shareIntent, "Chamar um amigo"));
        } catch (Exception e) {
            Toasty.error(this, "Não foi possível abrir o compartilhamento", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshNickname() {
        if (tvNickname != null) {
            String nick = NicknameHelper.getNickname(this);
            if (nick.isEmpty()) {
                tvNickname.setText(R.string.home_nickname_hint);
            } else {
                tvNickname.setText(nick);
            }
        }
    }

    public void openSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivity(intent);
    }

    // L2 (ideia 5): guia "Como jogar" so na primeira abertura.
    private void showGuideIfFirstTime() {
        if (!Preferences.getBoolean(this, Preferences.GUIDE_SEEN)) {
            startActivity(new Intent(this, GuideActivity.class));
        }
    }

    private void openUrl(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toasty.error(this, "Não foi possível abrir o link", Toast.LENGTH_SHORT).show();
        }
    }

    // v1.21: aviso de atualizacao. Reusa o mecanismo que ja existia
    // (ManifestManager busca o manifest.json no GitHub e compara o
    // versionCode), mas agora e so um AVISO na tela inicial: nao trava
    // a tela, nao bloqueia o JOGAR e da para fechar no X. Antes isso
    // abria a ForceUpdateActivity e encerrava a tela inicial.
    // Falha de rede = silencio total sobre atualizacao (sem aviso a
    // partir de cache velho); as novidades do changelog continuam.
    private void checkManifestAndUpdate() {
        ManifestManager.getInstance().fetchManifest(this, new ManifestManager.ManifestCallback() {
            @Override
            public void onSuccess(LauncherManifest manifest) {
                showUpdateNoticeIfNeeded(manifest);
                WhatsNewDialog.showIfNeeded(MainActivity.this, manifest);
            }

            @Override
            public void onError(Exception exception, LauncherManifest fallbackManifest) {
                if (fallbackManifest != null) {
                    WhatsNewDialog.showIfNeeded(MainActivity.this, fallbackManifest);
                }
            }
        });
    }

    private void showUpdateNoticeIfNeeded(LauncherManifest manifest) {
        if (manifest == null || manifest.getLauncher() == null) return;
        if (bannerUpdate == null || tvUpdateTitle == null) return;
        int remoteVerCode = manifest.getLauncher().getVersionCode();
        int currentVerCode = BuildConfig.VERSION_CODE;

        // So avisa quando o remoto e MAIS NOVO: com "!=" um manifest
        // remoto desatualizado mandaria baixar um APK antigo (downgrade).
        if (remoteVerCode <= 0 || remoteVerCode <= currentVerCode) {
            bannerUpdate.setVisibility(View.GONE);
            return;
        }
        if (remoteVerCode == dismissedUpdateCode) return;
        String remoteName = manifest.getLauncher().getVersionName();
        if (remoteName == null || remoteName.isEmpty()) remoteName = String.valueOf(remoteVerCode);
        pendingUpdateCode = remoteVerCode;
        updateApkUrl = manifest.getLauncher().getApkUrl();
        tvUpdateTitle.setText("Saiu a v" + remoteName + " — toque para baixar");
        bannerUpdate.setVisibility(View.VISIBLE);
        Log.i(TAG, "Aviso de atualizacao: instalada v" + BuildConfig.VERSION_NAME
                + ", disponivel v" + remoteName);
    }

    private void onPlayClicked() {
        // v1.22 L1: teto de FPS do modo bateria vale ao entrar no jogo
        LauncherExtras.applyFpsCap(this);
        GameLaunchHelper.executePlayFlow(this, 1, newNickname -> {
            if (tvNickname != null) tvNickname.setText(newNickname);
        });
    }

    private void refreshGameDataStatusAsync() {
        dataCheckExecutor.execute(() -> {
            GameDataStatus status = getGameDataStatus();
            cachedStatus = status;
            // Resto de instalacao antiga nao rebaixa dados completos.
            cachedIsInterrupted = status != GameDataStatus.COMPLETE
                    && hasInterruptedInstall(new File(Config.GAME_PATH));
            runOnUiThread(() -> updateGameDataStatusUI(status, cachedIsInterrupted));
        });
    }

    public GameDataStatus getGameDataStatus() {
        return evaluateGameDataStatus(this);
    }

    public static boolean hasInterruptedInstall(File gameDir) {
        if (gameDir == null || !gameDir.exists()) return false;
        File tmpDir = new File(gameDir, ".nexus_tmp");
        if (!tmpDir.exists() || !tmpDir.isDirectory()) return false;
        File[] files = tmpDir.listFiles();
        if (files == null || files.length == 0) return false;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.US);
            if (name.endsWith(".zip") || name.endsWith(".7z") || name.endsWith(".part") || name.endsWith(".tmp") || name.contains("extract")) {
                return true;
            }
        }
        return false;
    }

    // Arquivos-sentinela provados nos OBBs reais do pacote (main + patch):
    // o OBB principal sozinho já cria anim/data/models/texdb, e só o patch
    // traz data/gta.dat e texdb/gta3.img. Sem eles, as 5 pastas existem mas
    // os dados estão incompletos (pausa na etapa 2 da extração) e o jogo
    // fecha ao entrar. Tamanhos mínimos detectam arquivo truncado.
    // (models/gta3.img NÃO existe no pacote mobile — é texdb/gta3.img.)
    private static boolean hasRequiredGameFiles(File dir) {
        return fileAtLeast(new File(dir, "anim/ped.ifp"), 1000000L)
                && fileAtLeast(new File(dir, "models/effects.fxp"), 500000L)
                && fileAtLeast(new File(dir, "data/gta.dat"), 1000L)
                && fileAtLeast(new File(dir, "texdb/gta3.img"), 100000000L);
    }

    private static boolean fileAtLeast(File f, long minBytes) {
        return f != null && f.isFile() && f.length() >= minBytes;
    }

    public static GameDataStatus evaluateGameDataStatus(Context context) {
        String extRoot = "";
        try {
            File ext = Environment.getExternalStorageDirectory();
            if (ext != null) extRoot = ext.getAbsolutePath();
        } catch (Exception ignored) {}

        // v1.17: procura em TODOS os lugares conhecidos e escolhe pela
        // qualidade dos dados, nao pela ordem da lista. Antes a busca
        // parava na primeira pasta com 5 subpastas: uma instalacao parcial
        // em NexusMobile vencia dados completos em outro caminho e o
        // launcher mandava baixar 1,7 GB de novo. Agora pasta completa
        // sempre vence parcial, e resto de instalacao interrompida
        // (.nexus_tmp) nunca rebaixa dados completos.
        String[] candidatePaths = new String[] {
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
            // Dados que ja existem no celular de outro launcher ou do GTA
            // SA original: reaproveita onde estao, sem copiar nem baixar.
            "/storage/emulated/0/Android/data/com.sampunity.game/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.sampunity.game/files/",
            "/storage/emulated/0/Android/data/com.rockstargames.gtasa/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.rockstargames.gtasa/files/",
            "/storage/emulated/0/SAMP/",
            "/storage/emulated/0/SAMP/files/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/files/"
        };

        String[] topFolders = new String[] {"anim", "data", "models", "texdb", "SAMP"};
        java.util.Set<String> seen = new java.util.HashSet<>();
        File bestDir = null;
        String bestPath = null;
        int bestScore = -1;
        boolean bestComplete = false;
        boolean bestInterrupted = false;

        for (String p : candidatePaths) {
            if (p == null || p.isEmpty()) continue;
            if (!p.endsWith("/")) p += "/";
            if (!seen.add(p)) continue;
            File dir = new File(p);
            if (!dir.exists() || !dir.isDirectory()) continue;

            int folderCount = 0;
            for (String folderName : topFolders) {
                File f = new File(dir, folderName);
                if (f.exists() && f.isDirectory()) {
                    String[] list = f.list();
                    if (list != null && list.length > 0) folderCount++;
                }
            }
            int sentinelCount = countRequiredGameFiles(dir);
            // SAMP/ e criada pelo launcher: 4 pastas + sentinelas = completo.
            boolean complete = sentinelCount == 4 && folderCount >= 4;
            boolean interrupted = hasInterruptedInstall(dir);
            // Completo vale muito mais que qualquer parcial; entre iguais,
            // mais sentinelas/pastas vence; interrompida perde o desempate.
            int score = (complete ? 10000 : 0) + sentinelCount * 100 + folderCount * 10
                    + (interrupted ? 0 : 1);
            if (score > bestScore) {
                bestScore = score;
                bestDir = dir;
                bestPath = p;
                bestComplete = complete;
                bestInterrupted = interrupted;
            }
        }

        if (bestComplete && bestDir != null) {
            Config.setGamePath(bestPath);
            Utils.prepareSampDir(bestDir.getAbsolutePath());
            Log.i(TAG, "Dados completos reaproveitados em " + bestPath
                    + (bestInterrupted ? " (resto antigo em .nexus_tmp ignorado)" : ""));
            return GameDataStatus.COMPLETE;
        }

        // Sem dados completos VISIVEIS e sem permissao de acesso total:
        // os dados podem estar inteiros e apenas invisiveis (permissao
        // revogada ao desinstalar/reinstalar com assinatura nova). Pedir
        // a permissao, nunca baixar por cima.
        if (context != null && !Utils.hasStoragePermission(context)) {
            return GameDataStatus.NO_PERMISSION;
        }

        if (bestDir != null && bestScore > 1) {
            Config.setGamePath(bestPath);
            Utils.prepareSampDir(bestDir.getAbsolutePath());
            return GameDataStatus.INCOMPLETE;
        }
        if (hasInterruptedInstall(new File(Config.GAME_PATH))) {
            return GameDataStatus.INCOMPLETE;
        }
        return GameDataStatus.MISSING;
    }

    private static int countRequiredGameFiles(File dir) {
        int count = 0;
        if (fileAtLeast(new File(dir, "anim/ped.ifp"), 1000000L)) count++;
        if (fileAtLeast(new File(dir, "models/effects.fxp"), 500000L)) count++;
        if (fileAtLeast(new File(dir, "data/gta.dat"), 1000L)) count++;
        if (fileAtLeast(new File(dir, "texdb/gta3.img"), 100000000L)) count++;
        return count;
    }

    private void updateGameDataStatusUI(GameDataStatus status, boolean isInterrupted) {
        if (ivStatusIcon == null || tvStatusDesc == null || btnDownloadData == null) return;

        switch (status) {
            case COMPLETE:
                ivStatusIcon.setImageResource(R.drawable.ic_data_complete);
                tvStatusDesc.setText(R.string.home_data_complete);
                btnDownloadData.setVisibility(View.GONE);
                break;

            case INCOMPLETE:
                ivStatusIcon.setImageResource(R.drawable.ic_data_incomplete);
                if (isInterrupted) {
                    tvStatusDesc.setText("Instalação incompleta - continuar download");
                    btnDownloadData.setText("Continuar instalação");
                    btnDownloadData.setVisibility(View.VISIBLE);
                } else {
                    tvStatusDesc.setText(R.string.home_data_incomplete);
                    btnDownloadData.setText("Reparar dados do jogo");
                    btnDownloadData.setVisibility(View.VISIBLE);
                }
                break;

            case NO_PERMISSION:
                ivStatusIcon.setImageResource(R.drawable.ic_data_incomplete);
                tvStatusDesc.setText("Permissão de arquivos desligada — seus dados continuam no celular, não precisa baixar de novo");
                btnDownloadData.setText("Permitir acesso aos arquivos");
                btnDownloadData.setVisibility(View.VISIBLE);
                break;

            case MISSING:
            default:
                ivStatusIcon.setImageResource(R.drawable.ic_data_missing);
                tvStatusDesc.setText(R.string.home_data_missing);
                btnDownloadData.setText(R.string.home_download_prompt);
                btnDownloadData.setVisibility(View.VISIBLE);
                break;
        }
    }

    // v1.21: cartao do servidor na tela inicial, antes do JOGAR.
    // Consulta SA-MP em segundo plano: "i" (jogadores) + "p" (ping),
    // timeout de ~2 s por consulta (SampQuery). Nunca trava a tela e
    // NUNCA impede de jogar: se o servidor nao responder, so avisa.
    // SampQuery lanca excecao no timeout (corrigido na v1.21: antes
    // voltava buffer zerado e mostrava "online" com o servidor fora).
    private void refreshServerStatusAsync() {
        if (tvServerStatus == null) return;
        tvServerStatus.setText("● Verificando o servidor...");
        tvServerStatus.setTextColor(0xFFC3B5D9);
        serverCheckExecutor.execute(() -> {
            String statusText;
            String playersText;
            int statusColor;
            SampQuery query = null;
            try {
                query = new SampQuery(Links.SERVER_IP, Links.SERVER_PORT);
                String[] info = query.getInfo();
                int players = Integer.parseInt(info[1]);
                int maxPlayers = Integer.parseInt(info[2]);
                // Ping e um extra: se so ele falhar, o servidor continua
                // online na tela, sem numero inventado.
                long pingMs = -1;
                try {
                    pingMs = query.getPing();
                } catch (Throwable ignored) {}
                statusText = "● Servidor online";
                statusColor = 0xFF10B981;
                playersText = players + (players == 1 ? " jogador" : " jogadores")
                        + " de " + maxPlayers
                        + (pingMs >= 0 ? " • ping " + pingMs + " ms" : "")
                        + " • " + Links.SERVER_IP + ":" + Links.SERVER_PORT;
            } catch (Throwable t) {
                statusText = "● Servidor sem resposta agora";
                statusColor = 0xFFEF4444;
                playersText = "Pode ser sua internet ou o servidor fora do ar. "
                        + "Toque aqui para tentar de novo — o JOGAR continua liberado.";
            } finally {
                if (query != null) {
                    try { query.close(); } catch (Throwable ignored) {}
                }
            }
            final String fStatus = statusText;
            final String fPlayers = playersText;
            final int fColor = statusColor;
            runOnUiThread(() -> {
                if (tvServerStatus != null) {
                    tvServerStatus.setText(fStatus);
                    tvServerStatus.setTextColor(fColor);
                }
                if (tvServerPlayers != null) {
                    tvServerPlayers.setText(fPlayers);
                }
            });
        });
    }

    private void checkStoragePermission() {
        if (!Utils.hasStoragePermission(this)) {
            new AlertDialog.Builder(this)
                .setTitle("Seus dados continuam no celular")
                .setMessage("O Nexus perdeu a permissão de acesso a todos os arquivos "
                        + "(isso acontece ao desinstalar e instalar de novo). Sem ela, o "
                        + "launcher não enxerga os dados do jogo que já estão no celular "
                        + "e parece que sumiram — mas não sumiram e NÃO precisa baixar de novo.\n\n"
                        + "Toque em Abrir configurações, ative \"Permitir acesso a todos "
                        + "os arquivos\" para o Nexus e volte: ele encontra os dados sozinho.")
                .setCancelable(true)
                .setPositiveButton("Abrir configurações", (dialog, which) -> {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        } else {
                            ActivityCompat.requestPermissions(this,
                                new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 100);
                        }
                    } catch (Exception e) {
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    }
                })
                .setNegativeButton("Depois", (dialog, which) -> dialog.dismiss())
                .show();
        }
    }

    @Override
    public void onBackPressed() {
        if (doubleBackToExitPressedOnce) {
            super.onBackPressed();
            return;
        }

        this.doubleBackToExitPressedOnce = true;
        Toasty.info(this, "Para sair, aperte o botão voltar novamente", Toast.LENGTH_SHORT).show();

        handler.postDelayed(() -> doubleBackToExitPressedOnce = false, 2000);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        dataCheckExecutor.shutdownNow();
        serverCheckExecutor.shutdownNow();
    }
}
