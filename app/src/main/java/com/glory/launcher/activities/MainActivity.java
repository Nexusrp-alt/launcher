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
        MISSING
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

        // Request storage permission if needed
        checkStoragePermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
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
                if (cachedStatus == GameDataStatus.MISSING || cachedStatus == GameDataStatus.INCOMPLETE) {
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

    private void checkManifestAndUpdate() {
        ManifestManager.getInstance().fetchManifest(this, new ManifestManager.ManifestCallback() {
            @Override
            public void onSuccess(LauncherManifest manifest) {
                checkForceUpdate(manifest);
                WhatsNewDialog.showIfNeeded(MainActivity.this, manifest);
            }

            @Override
            public void onError(Exception exception, LauncherManifest fallbackManifest) {
                if (fallbackManifest != null) {
                    checkForceUpdate(fallbackManifest);
                    WhatsNewDialog.showIfNeeded(MainActivity.this, fallbackManifest);
                }
            }
        });
    }

    private void checkForceUpdate(LauncherManifest manifest) {
        if (manifest == null || manifest.getLauncher() == null) return;
        int remoteVerCode = manifest.getLauncher().getVersionCode();
        int currentVerCode = BuildConfig.VERSION_CODE;

        // Só força atualização quando o remoto é MAIS NOVO: com "!=" um
        // manifest remoto desatualizado (ex.: v1.3 publicada, aparelho já
        // na v1.4) forçava um DOWNGRADE para o APK antigo.
        if (remoteVerCode > 0 && remoteVerCode > currentVerCode) {
            if (BuildConfig.DEBUG) {
                Log.i(TAG, "Launcher version mismatch (DEBUG build, not blocking): " + currentVerCode + " vs " + remoteVerCode);
            } else {
                Intent intent = new Intent(this, ForceUpdateActivity.class);
                intent.putExtra(ForceUpdateActivity.EXTRA_APK_URL, manifest.getLauncher().getApkUrl());
                intent.putExtra(ForceUpdateActivity.EXTRA_REMOTE_VERSION_NAME, manifest.getLauncher().getVersionName());
                intent.putExtra(ForceUpdateActivity.EXTRA_REMOTE_VERSION_CODE, remoteVerCode);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }
        }
    }

    private void onPlayClicked() {
        GameLaunchHelper.executePlayFlow(this, 1, newNickname -> {
            if (tvNickname != null) tvNickname.setText(newNickname);
        });
    }

    private void refreshGameDataStatusAsync() {
        dataCheckExecutor.execute(() -> {
            GameDataStatus status = getGameDataStatus();
            cachedStatus = status;
            cachedIsInterrupted = hasInterruptedInstall(new File(Config.GAME_PATH));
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
            if (ext != null) {
                extRoot = ext.getAbsolutePath();
            }
        } catch (Exception ignored) {}

        String[] candidatePaths = new String[] {
            Config.GAME_PATH,
            "/storage/emulated/0/NexusMobile/",
            "/storage/emulated/0/NexusMobile/files/",
            extRoot.isEmpty() ? "" : extRoot + "/NexusMobile/",
            extRoot.isEmpty() ? "" : extRoot + "/NexusMobile/files/",
            "/storage/emulated/0/GTA/",
            "/storage/emulated/0/GTA/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.nexus.launcher/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.nexus.launcher/files/",
            // Dados que já existem no celular de outro launcher ou do GTA SA original:
            // SAMP Launcher Unity e GTA San Andreas (Rockstar) — o Nexus usa os
            // arquivos onde eles já estão, sem precisar copiar nada.
            "/storage/emulated/0/Android/data/com.sampunity.game/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.sampunity.game/files/",
            "/storage/emulated/0/Android/data/com.rockstargames.gtasa/files/",
            extRoot.isEmpty() ? "" : extRoot + "/Android/data/com.rockstargames.gtasa/files/",
            "/storage/emulated/0/SAMP/",
            "/storage/emulated/0/SAMP/files/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/",
            extRoot.isEmpty() ? "" : extRoot + "/SAMP/files/"
        };

        File selectedDir = null;
        int maxPresentCount = 0;
        boolean selectedInterrupted = false;

        String[] topFolders = new String[] {"anim", "data", "models", "texdb", "SAMP"};

        for (String p : candidatePaths) {
            if (p == null || p.isEmpty()) continue;
            if (!p.endsWith("/")) p += "/";
            File dir = new File(p);
            if (!dir.exists() || !dir.isDirectory()) continue;

            int count = 0;
            for (String folderName : topFolders) {
                File f = new File(dir, folderName);
                if (f.exists() && f.isDirectory()) {
                    String[] list = f.list();
                    if (list != null && list.length > 0) {
                        count++;
                    }
                }
            }

            boolean interrupted = hasInterruptedInstall(dir);

            // Uma pasta com instalação interrompida NUNCA pode roubar a seleção
            // de uma pasta limpa com a mesma contagem — só o contrário: uma
            // pasta limpa desempata contra uma interrompida. Antes, a cláusula
            // invertida deixava um .nexus_tmp órfão num diretório parcial
            // (ex.: /GTA/ com 4 pastas) roubar a seleção do NexusMobile com
            // as mesmas 4 pastas e marcar INCOMPLETO com os dados inteiros.
            if (count > maxPresentCount
                    || (count == maxPresentCount && selectedDir == null)
                    || (!interrupted && count == maxPresentCount && selectedInterrupted)) {
                maxPresentCount = count;
                selectedDir = dir;
                selectedInterrupted = interrupted;
                Config.setGamePath(p);
            }

            if (count == 5) {
                break;
            }
        }

        if (selectedDir == null) {
            File defaultDir = new File(Config.GAME_PATH);
            if (hasInterruptedInstall(defaultDir)) {
                return GameDataStatus.INCOMPLETE;
            }
            return GameDataStatus.MISSING;
        }

        Utils.prepareSampDir(selectedDir.getAbsolutePath());

        // A pasta SAMP acabou de ser criada pelo prepareSampDir — se ela era a
        // única que faltava, os dados estão completos já nesta verificação.
        if (maxPresentCount == 4) {
            File sampDir = new File(selectedDir, "SAMP");
            if (sampDir.exists() && sampDir.isDirectory()) {
                maxPresentCount = 5;
            }
        }

        if (maxPresentCount == 5) {
            if (selectedInterrupted) {
                return GameDataStatus.INCOMPLETE;
            }
            // 5 pastas não bastam: sem os arquivos-sentinela (vindos do OBB
            // de patch, etapa 2) os dados estão incompletos e o jogo fecha
            // ao entrar — marcar INCOMPLETO em vez de COMPLETO falso.
            if (!hasRequiredGameFiles(selectedDir)) {
                return GameDataStatus.INCOMPLETE;
            }
            return GameDataStatus.COMPLETE;
        } else if (maxPresentCount > 0) {
            return GameDataStatus.INCOMPLETE;
        } else {
            if (selectedInterrupted) {
                return GameDataStatus.INCOMPLETE;
            }
            return GameDataStatus.MISSING;
        }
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

            case MISSING:
            default:
                ivStatusIcon.setImageResource(R.drawable.ic_data_missing);
                tvStatusDesc.setText(R.string.home_data_missing);
                btnDownloadData.setText(R.string.home_download_prompt);
                btnDownloadData.setVisibility(View.VISIBLE);
                break;
        }
    }

    // Cartao do servidor na tela inicial: consulta SA-MP (UDP "i") em
    // segundo plano. SampQuery.getInfo() lanca excecao quando o servidor
    // nao responde (timeout) — por isso o catch de Throwable e o texto
    // honesto de "sem resposta", nunca um crash nem um "online" falso.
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
                statusText = "● Servidor online";
                statusColor = 0xFF10B981;
                playersText = players + " de " + maxPlayers + " jogadores • "
                        + Links.SERVER_IP + ":" + Links.SERVER_PORT;
            } catch (Throwable t) {
                statusText = "● Servidor sem resposta";
                statusColor = 0xFFEF4444;
                playersText = "Confira sua internet e toque para tentar de novo";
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
                .setTitle("Permissão de armazenamento necessária")
                .setMessage("Para ler os dados do jogo, permita o acesso aos arquivos para o aplicativo.")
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
