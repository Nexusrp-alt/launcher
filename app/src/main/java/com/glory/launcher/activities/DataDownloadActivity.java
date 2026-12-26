package com.glory.launcher.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.glory.Config;
import com.glory.Utils;
import com.glory.game.R;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.network.model.LauncherManifest;
import com.glory.launcher.services.DataDownloadService;
import com.glory.launcher.util.PersianUtils;
import com.glory.launcher.util.StorageSpaceChecker;

import java.io.File;

public class DataDownloadActivity extends AppCompatActivity implements DataDownloadService.DownloadListener {

    // A VerifyRepairActivity manda true quando o reparo ja arrancou: a tela
    // so observa o progresso, sem arrancar o pipeline normal junto.
    public static final String EXTRA_REPAIR_STARTED = "extra_repair_started";

    private TextView tvProgressPercent;
    private TextView tvProgressBytes;
    private ProgressBar pbDownload;
    private TextView tvDownloadSpeed;
    private TextView tvDownloadEta;
    private TextView tvStatusMessage;

    private TextView step1Badge;
    private TextView step1Text;
    private TextView step2Badge;
    private TextView step2Text;
    private TextView step3Badge;
    private TextView step3Text;
    private TextView step4Badge;
    private TextView step4Text;

    private LinearLayout layoutActions;
    private Button btnPauseResume;
    private Button btnCancel;
    private Button btnRetry;
    private Button btnFinish;

    private boolean isPaused = false;
    // v1.17: fluxo de download so arranca uma vez e so com permissao.
    private boolean downloadFlowStarted = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_data_download);

        initViews();
        setupListeners();

        // Só arranca o serviço se não há um download em andamento/pausado:
        // antes, reabrir a tela (ex.: voltar e entrar de novo) mandava
        // ACTION_START, que zera isPaused e enfileirava um segundo pipeline
        // — uma pausa feita pelo usuário era desfeita sozinha.
        boolean repairStarted = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_REPAIR_STARTED, false);
        downloadFlowStarted = repairStarted;
        maybeStartDownloadFlow();
    }

    /** v1.17: ordem certa antes de qualquer download:
     *  1) sem permissao de arquivos -> pede a permissao (dados podem ja
     *     estar no celular, invisiveis); NUNCA baixa por cima;
     *  2) dados completos em qualquer caminho conhecido -> reaproveita,
     *     mostra concluido, nao baixa nada;
     *  3) so entao espaco/Wi-Fi/confirmacao do download. */
    private void maybeStartDownloadFlow() {
        if (downloadFlowStarted) return;
        DataDownloadService.ProgressInfo cur = DataDownloadService.getCurrentProgress();
        if (cur != null && cur.step != DataDownloadService.DownloadStep.IDLE
                && cur.step != DataDownloadService.DownloadStep.ERROR) {
            downloadFlowStarted = true;
            return;
        }
        if (!Utils.hasStoragePermission(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Seus dados continuam no celular")
                    .setMessage("O Nexus perdeu a permissão de acesso a todos os arquivos "
                            + "(acontece ao desinstalar e instalar de novo). Sem ela, os "
                            + "dados do jogo ficam invisíveis e parece que sumiram — mas "
                            + "não precisa baixar de novo.\n\nAtive \"Permitir acesso a "
                            + "todos os arquivos\" para o Nexus e volte para esta tela: "
                            + "ele encontra os dados sozinho.")
                    .setCancelable(false)
                    .setPositiveButton("Abrir permissões", (dialog, which) -> {
                        try {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                android.content.Intent intent = new android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                                intent.setData(android.net.Uri.parse("package:" + getPackageName()));
                                startActivity(intent);
                            } else {
                                startActivity(new android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:" + getPackageName())));
                            }
                        } catch (Exception ignored) {}
                    })
                    .setNegativeButton("Voltar", (dialog, which) -> finish())
                    .show();
            return;
        }
        if (MainActivity.evaluateGameDataStatus(this) == MainActivity.GameDataStatus.COMPLETE) {
            downloadFlowStarted = true;
            tvStatusMessage.setText("Dados do jogo já estão no celular e foram reaproveitados. "
                    + "Não precisou baixar nada de novo. Pronto para jogar!");
            tvStatusMessage.setTextColor(0xFF2ECC71);
            tvProgressPercent.setText(PersianUtils.toPersianDigits("100") + "%");
            pbDownload.setProgress(100);
            layoutActions.setVisibility(View.GONE);
            btnRetry.setVisibility(View.GONE);
            btnFinish.setVisibility(View.VISIBLE);
            return;
        }
        downloadFlowStarted = true;
        LauncherManifest manifest = ManifestManager.getInstance().getManifest(this);
        if (manifest == null || manifest.getData() == null
                || manifest.getData().getFiles() == null
                || manifest.getData().getFiles().isEmpty()) {
            // Ciclo4: primeira instalacao sem cache (abriu rapido demais
            // ou a busca da tela inicial falhou) so lia o cache vazio e
            // o Tentar de novo repetia o mesmo erro para sempre. Busca
            // agora; erro vira aviso PT com Tentar de novo de verdade.
            tvStatusMessage.setText("Lendo as informações do jogo...");
            ManifestManager.getInstance().fetchManifest(this,
                    new ManifestManager.ManifestCallback() {
                        @Override
                        public void onSuccess(LauncherManifest fetched) {
                            if (isFinishing() || isDestroyed()) return;
                            startDownloadIfEnoughSpace(fetched);
                        }
                        @Override
                        public void onError(Exception exception,
                                            LauncherManifest fallback) {
                            if (isFinishing() || isDestroyed()) return;
                            if (fallback != null && fallback.getData() != null
                                    && fallback.getData().getFiles() != null
                                    && !fallback.getData().getFiles().isEmpty()) {
                                startDownloadIfEnoughSpace(fallback);
                                return;
                            }
                            downloadFlowStarted = false;
                            tvStatusMessage.setText("Não consegui ler as informações do jogo. "
                                    + "Confira sua internet e toque em Tentar de novo.");
                            tvStatusMessage.setTextColor(0xFFEF4444);
                            layoutActions.setVisibility(View.GONE);
                            btnRetry.setVisibility(View.VISIBLE);
                            btnFinish.setVisibility(View.GONE);
                        }
                    });
            return;
        }
        startDownloadIfEnoughSpace(manifest);
    }

    /** Ciclo4: Android 13+ so mostra a notificacao do download se a
     *  permissao for pedida (nunca era). Pede sem travar: negou, o
     *  download roda igual, so sem notificacao. */
    private void requestNotificationPermissionIfNeeded() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4101);
            }
        } catch (Exception ignored) {}
    }

    // Ideia 2: avisa ANTES de baixar. Sem espaco livre suficiente, mostra
    // o aviso e NAO inicia o servico — o jogador nao espera o download
    // para so descobrir no meio que nao cabe. Devolve false quando o
    // download nao foi iniciado. Se nao der para medir o espaco ou o
    // manifest nao trouxer tamanho, deixa o servico decidir (ele checa
    // de novo antes de baixar).
    private boolean startDownloadIfEnoughSpace(LauncherManifest manifest) {
        // Ciclo3: desconta o ja baixado (livre ja exclui esses bytes).
        long neededBytes = StorageSpaceChecker.requiredBytes(manifest,
                DataDownloadService.existingDownloadBytes(manifest));
        if (neededBytes <= 0) {
            confirmDownload(manifest);
            return true;
        }
        long freeBytes = StorageSpaceChecker.freeBytes(new File(Config.GAME_PATH));
        if (freeBytes < 0 || freeBytes >= neededBytes) {
            confirmDownload(manifest);
            return true;
        }
        new AlertDialog.Builder(this)
                .setTitle("Sem espaço livre suficiente")
                .setMessage("Para baixar e instalar os dados do jogo precisa de "
                        + PersianUtils.formatBytes(neededBytes) + " livres a mais "
                        + "(o que já baixou foi descontado), mas o celular só tem "
                        + PersianUtils.formatBytes(freeBytes) + " livres.\n\n"
                        + "Libere espaço (apague fotos, vídeos ou aplicativos que não usa) "
                        + "e tente de novo. O download não foi iniciado.")
                .setCancelable(false)
                .setPositiveButton("Voltar", (dialog, which) -> finish())
                .show();
        return false;
    }

    // B6: aviso de tamanho ANTES de baixar (1,7 GB) + trava de Wi-Fi.
    private void confirmDownload(LauncherManifest manifest) {
        long total = 0;
        try {
            if (manifest != null && manifest.getData() != null
                    && manifest.getData().getFiles() != null) {
                for (LauncherManifest.DataFile df : manifest.getData().getFiles()) {
                    if (df != null) total += df.getSize();
                }
            }
        } catch (Exception ignored) {}
        String sizeText = total > 0 ? PersianUtils.formatBytes(total) : "1,7 GB";
        boolean wifiOnly = DataDownloadService.isWifiOnlyEnabled(this);
        boolean onWifi = DataDownloadService.isOnWifi(this);

        if (wifiOnly && !onWifi) {
            new AlertDialog.Builder(this)
                    .setTitle("Conecte no Wi-Fi para baixar")
                    .setMessage("Os dados do jogo têm " + sizeText + ". A opção "
                            + "\"Baixar só no Wi-Fi\" está ligada (Configurações) e você "
                            + "não está no Wi-Fi agora.\n\nConecte no Wi-Fi e tente de novo "
                            + "para não gastar os dados do chip.")
                    .setCancelable(false)
                    .setPositiveButton("Voltar", (dialog, which) -> finish())
                    .show();
            return;
        }
        String wifiText = onWifi
                ? "Você está no Wi-Fi. Se o Wi-Fi cair, o download pausa sozinho."
                : "Atenção: você NÃO está no Wi-Fi. Baixar " + sizeText
                        + " nos dados do chip pode acabar com seu plano.";
        new AlertDialog.Builder(this)
                .setTitle("Baixar dados do jogo (" + sizeText + ")")
                .setMessage(wifiText + "\n\nDepois de baixar, o jogo ocupa cerca de "
                        + "2,6 GB no celular. Se pausar, continua de onde parou.")
                .setCancelable(false)
                .setPositiveButton("Baixar agora", (dialog, which) -> {
                    requestNotificationPermissionIfNeeded();
                    DataDownloadService.start(this, manifest);
                })
                .setNegativeButton("Agora não", (dialog, which) -> finish())
                .show();
    }

    private void initViews() {
        tvProgressPercent = findViewById(R.id.tv_progress_percent);
        tvProgressBytes = findViewById(R.id.tv_progress_bytes);
        pbDownload = findViewById(R.id.pb_download);
        tvDownloadSpeed = findViewById(R.id.tv_download_speed);
        tvDownloadEta = findViewById(R.id.tv_download_eta);
        tvStatusMessage = findViewById(R.id.tv_status_message);

        step1Badge = findViewById(R.id.step_1_badge);
        step1Text = findViewById(R.id.step_1_text);
        step2Badge = findViewById(R.id.step_2_badge);
        step2Text = findViewById(R.id.step_2_text);
        step3Badge = findViewById(R.id.step_3_badge);
        step3Text = findViewById(R.id.step_3_text);
        step4Badge = findViewById(R.id.step_4_badge);
        step4Text = findViewById(R.id.step_4_text);

        layoutActions = findViewById(R.id.layout_actions);
        btnPauseResume = findViewById(R.id.btn_pause_resume);
        btnCancel = findViewById(R.id.btn_cancel);
        btnRetry = findViewById(R.id.btn_retry);
        btnFinish = findViewById(R.id.btn_finish);
    }

    private void setupListeners() {
        btnPauseResume.setOnClickListener(v -> {
            if (isPaused) {
                isPaused = false;
                btnPauseResume.setText("Pausar");
                DataDownloadService.resume(this);
            } else {
                isPaused = true;
                btnPauseResume.setText("Continuar");
                DataDownloadService.pause(this);
            }
        });

        btnCancel.setOnClickListener(v -> {
            DataDownloadService.cancel(this);
            finish();
        });

        btnRetry.setOnClickListener(v -> {
            layoutActions.setVisibility(View.VISIBLE);
            btnRetry.setVisibility(View.GONE);
            tvStatusMessage.setTextColor(0xFFDFD7EE);
            downloadFlowStarted = false;
            maybeStartDownloadFlow();
        });

        btnFinish.setOnClickListener(v -> {
            setResult(RESULT_OK);
            finish();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        DataDownloadService.addListener(this);
        // Voltou das configuracoes de permissao: reavalia (pode encontrar
        // os dados completos e nao baixar nada).
        maybeStartDownloadFlow();
    }

    @Override
    protected void onPause() {
        super.onPause();
        DataDownloadService.removeListener(this);
    }

    @Override
    public void onProgress(DataDownloadService.ProgressInfo info) {
        if (info == null) return;

        runOnUiThread(() -> {
            updateSteps(info.step);

            tvProgressPercent.setText(PersianUtils.toPersianDigits(info.percent) + "%");
            pbDownload.setProgress(info.percent);

            String formattedDownloaded = PersianUtils.formatBytes(info.bytesDownloaded);
            String formattedTotal = PersianUtils.formatBytes(info.totalBytes);
            tvProgressBytes.setText(formattedDownloaded + " de " + formattedTotal);

            tvDownloadSpeed.setText(PersianUtils.formatSpeed(info.speedBytesPerSec));
            if (info.etaSeconds > 0) {
                tvDownloadEta.setText(PersianUtils.formatDuration(info.etaSeconds) + " restantes");
            } else {
                tvDownloadEta.setText("--:--");
            }

            if (info.statusText != null && !info.statusText.isEmpty()) {
                tvStatusMessage.setText(info.statusText);
            }

            if (info.step == DataDownloadService.DownloadStep.PAUSED) {
                isPaused = true;
                btnPauseResume.setText("Continuar");
            } else if (info.step == DataDownloadService.DownloadStep.DOWNLOADING) {
                isPaused = false;
                btnPauseResume.setText("Pausar");
            }
        });
    }

    @Override
    public void onComplete() {
        runOnUiThread(() -> {
            setStepDone(step1Badge, step1Text);
            setStepDone(step2Badge, step2Text);
            setStepDone(step3Badge, step3Text);
            setStepDone(step4Badge, step4Text);

            tvProgressPercent.setText(PersianUtils.toPersianDigits("100") + "%");
            pbDownload.setProgress(100);
            tvDownloadSpeed.setText("Concluído");
            tvDownloadEta.setText("00:00");
            tvStatusMessage.setText("Dados do jogo instalados com sucesso. Pronto para jogar!");
            tvStatusMessage.setTextColor(0xFF2ECC71);

            layoutActions.setVisibility(View.GONE);
            btnRetry.setVisibility(View.GONE);
            btnFinish.setVisibility(View.VISIBLE);
        });
    }

    @Override
    public void onError(String message) {
        runOnUiThread(() -> {
            tvStatusMessage.setText(message != null ? message : "Ocorreu um erro ao baixar ou instalar os dados");
            tvStatusMessage.setTextColor(0xFFEF4444);
            layoutActions.setVisibility(View.GONE);
            btnRetry.setVisibility(View.VISIBLE);
            btnFinish.setVisibility(View.GONE);
        });
    }

    private void updateSteps(DataDownloadService.DownloadStep step) {
        switch (step) {
            case CHECKING_SPACE:
            case DOWNLOADING:
                setStepActive(step1Badge, step1Text);
                setStepPending(step2Badge, step2Text);
                setStepPending(step3Badge, step3Text);
                setStepPending(step4Badge, step4Text);
                break;

            case VERIFYING:
                setStepDone(step1Badge, step1Text);
                setStepActive(step2Badge, step2Text);
                setStepPending(step3Badge, step3Text);
                setStepPending(step4Badge, step4Text);
                break;

            case EXTRACTING:
                setStepDone(step1Badge, step1Text);
                setStepDone(step2Badge, step2Text);
                setStepActive(step3Badge, step3Text);
                setStepPending(step4Badge, step4Text);
                break;

            case COMPLETED:
                setStepDone(step1Badge, step1Text);
                setStepDone(step2Badge, step2Text);
                setStepDone(step3Badge, step3Text);
                setStepDone(step4Badge, step4Text);
                break;

            default:
                break;
        }
    }

    private void setStepActive(TextView badge, TextView text) {
        badge.setBackgroundResource(R.drawable.nexus_bg_step_circle_active);
        badge.setTextColor(0xFFFFFFFF);
        text.setTextColor(0xFFF5A30A);
    }

    private void setStepDone(TextView badge, TextView text) {
        badge.setBackgroundResource(R.drawable.nexus_bg_step_circle_done);
        badge.setTextColor(0xFFFFFFFF);
        text.setTextColor(0xFF2ECC71);
    }

    private void setStepPending(TextView badge, TextView text) {
        badge.setBackgroundResource(R.drawable.nexus_bg_step_circle_pending);
        badge.setTextColor(0xFFA69BBB);
        text.setTextColor(0xFF7A6899);
    }

    @Override
    public void onBackPressed() {
        // Safe exit
        super.onBackPressed();
    }
}
