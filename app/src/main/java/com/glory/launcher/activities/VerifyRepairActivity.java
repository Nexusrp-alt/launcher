package com.glory.launcher.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.glory.Config;
import com.glory.Utils;
import com.glory.game.R;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.network.model.LauncherManifest;
import com.glory.launcher.services.DataDownloadService;
import com.glory.launcher.util.GameDataVerifier;
import com.glory.launcher.util.PersianUtils;
import com.glory.launcher.util.StorageSpaceChecker;

import java.io.File;

/**
 * Ideia 1 (PESQUISA-MELHORIAS-20261210, Parte 2, item 1): tela
 * "Verificar arquivos".
 *
 * Ao abrir, confere os dados instalados (GameDataVerifier) numa thread de
 * fundo — o SHA-256 do pacote em cache demora — e mostra o resultado. Se
 * faltar algo, o botao "Reparar arquivos" chama o servico em modo reparo
 * (ACTION_REPAIR): pacote em cache valido = so re-extrai, sem baixar;
 * pacote ausente/corrompido = baixa so o pacote (o fluxo normal do
 * servico ja pula o que estiver completo e valido).
 *
 * Antes de reparar, checa o espaco livre (ideia 2): sem espaco, avisa e
 * nao comeca nada.
 */
public class VerifyRepairActivity extends AppCompatActivity {

    private TextView tvVerifyStatus;
    private TextView tvVerifyResult;
    private ProgressBar pbVerify;
    private Button btnRepair;
    private Button btnVerifyAgain;
    private Button btnBack;

    private GameDataVerifier.Result lastResult;
    private volatile boolean isVerifying = false;
    // Ciclo4: sem cache, busca as informacoes uma vez em vez de o
    // Verificar de novo repetir o mesmo erro para sempre.
    private boolean manifestFetchTried = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_verify_repair);

        tvVerifyStatus = findViewById(R.id.tv_verify_status);
        tvVerifyResult = findViewById(R.id.tv_verify_result);
        pbVerify = findViewById(R.id.pb_verify);
        btnRepair = findViewById(R.id.btn_repair);
        btnVerifyAgain = findViewById(R.id.btn_verify_again);
        btnBack = findViewById(R.id.btn_back);

        btnRepair.setOnClickListener(v -> onRepairClicked());
        btnVerifyAgain.setOnClickListener(v -> runVerification());
        btnBack.setOnClickListener(v -> finish());

        runVerification();
    }

    private void runVerification() {
        if (isVerifying) return;
        isVerifying = true;
        pbVerify.setVisibility(View.VISIBLE);
        btnRepair.setVisibility(View.GONE);
        btnVerifyAgain.setVisibility(View.GONE);
        tvVerifyStatus.setText("Verificando arquivos, aguarde...");
        tvVerifyResult.setText("");

        new Thread(() -> {
            // v1.17: primeiro localiza a melhor pasta conhecida (completa
            // vence parcial) e detecta permissao revogada. Sem permissao,
            // nao verifica nem repara: os dados podem estar inteiros e
            // invisiveis, e reparar/baixar por cima e o erro a evitar.
            MainActivity.GameDataStatus status =
                    MainActivity.evaluateGameDataStatus(this);
            if (status == MainActivity.GameDataStatus.NO_PERMISSION
                    || !Utils.hasStoragePermission(this)) {
                GameDataVerifier.Result result = new GameDataVerifier.Result();
                result.manifestError = true;
                result.summary = "Permissão de acesso a todos os arquivos desligada. "
                        + "Seus dados continuam no celular, só estão invisíveis para o "
                        + "Nexus. Ative a permissão para o Nexus nas configurações "
                        + "do Android e toque em Verificar de novo. Não baixe de novo.";
                runOnUiThread(() -> showResult(result));
                return;
            }
            LauncherManifest manifest = ManifestManager.getInstance().getManifest(this);
            if ((manifest == null || manifest.getData() == null) && !manifestFetchTried) {
                manifestFetchTried = true;
                ManifestManager.getInstance().fetchManifest(this,
                        new ManifestManager.ManifestCallback() {
                            @Override
                            public void onSuccess(LauncherManifest fetched) {
                                isVerifying = false;
                                if (!isFinishing() && !isDestroyed()) runVerification();
                            }
                            @Override
                            public void onError(Exception exception,
                                                LauncherManifest fallback) {
                                isVerifying = false;
                                if (!isFinishing() && !isDestroyed()) runVerification();
                            }
                        });
                return;
            }
            GameDataVerifier.Result result =
                    GameDataVerifier.verify(new File(Config.GAME_PATH), manifest);
            runOnUiThread(() -> showResult(result));
        }).start();
    }

    private void showResult(GameDataVerifier.Result result) {
        isVerifying = false;
        lastResult = result;
        pbVerify.setVisibility(View.GONE);
        btnVerifyAgain.setVisibility(View.VISIBLE);

        if (result == null || result.manifestError) {
            tvVerifyStatus.setText("Não foi possível verificar");
            tvVerifyResult.setText(result != null ? result.summary
                    : "Não foi possível ler as informações do jogo. Confira sua internet e toque em Verificar de novo.");
            btnRepair.setVisibility(View.GONE);
            return;
        }

        if (result.installedOk) {
            tvVerifyStatus.setText("Arquivos do jogo certos");
            tvVerifyStatus.setTextColor(0xFF2ECC71);
        } else {
            tvVerifyStatus.setText("Arquivos incompletos");
            tvVerifyStatus.setTextColor(0xFFEF4444);
        }
        tvVerifyResult.setText(result.summary);
        btnRepair.setVisibility(result.needsRepair ? View.VISIBLE : View.GONE);
    }

    private void onRepairClicked() {
        if (lastResult == null || !lastResult.needsRepair) return;

        LauncherManifest manifest = ManifestManager.getInstance().getManifest(this);
        if (manifest == null || manifest.getData() == null) {
            Toast.makeText(this,
                    "Não foi possível ler as informações do jogo. Confira sua internet e toque em Verificar de novo.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        // Ideia 2: sem espaco livre, avisa e nao comeca o reparo. Se o
        // pacote em cache estiver valido, o reparo e so extracao — ai o
        // espaco necessario e menor (tamanho extraido + margem).
        boolean needsDownload = lastResult.zipStatus != GameDataVerifier.CachedZipStatus.VALID
                && lastResult.zipStatus != GameDataVerifier.CachedZipStatus.NO_HASH;
        long neededBytes;
        if (needsDownload) {
            // Ciclo3: desconta o ja baixado (livre ja exclui esses bytes).
            // Com pacote em cache valido nao desconta: a conta menor
            // abaixo ja nao cobra o zip.
            neededBytes = StorageSpaceChecker.requiredBytes(manifest,
                    DataDownloadService.existingDownloadBytes(manifest));
        } else {
            neededBytes = manifest.getData().getExtractedSize()
                    + StorageSpaceChecker.EXTRA_SAFETY_BYTES;
        }
        File gameDir = new File(Config.GAME_PATH);
        long freeBytes = StorageSpaceChecker.freeBytes(gameDir);
        if (neededBytes > 0 && freeBytes >= 0 && freeBytes < neededBytes) {
            showNoSpaceDialog(neededBytes, freeBytes);
            return;
        }

        // B5/B6: verdade antes de reparar — sem pacote em cache valido,
        // reparar pode baixar 1,7 GB. Com cache valido, nao baixa nada
        // (restaura so o arquivo quebrado, ou re-extrai).
        String repairText = needsDownload
                ? "Reparar pode baixar 1,7 GB — use Wi-Fi. "
                        + (DataDownloadService.isWifiOnlyEnabled(this)
                                && !DataDownloadService.isOnWifi(this)
                                ? "A opção \"Baixar só no Wi-Fi\" está ligada e você não "
                                        + "está no Wi-Fi: conecte antes de continuar."
                                : "Se o Wi-Fi cair, o download pausa sozinho.")
                : "O pacote já está no celular: o reparo não baixa nada, "
                        + "só conserta os arquivos quebrados.";
        new AlertDialog.Builder(this)
                .setTitle("Reparar arquivos")
                .setMessage(repairText)
                .setCancelable(false)
                .setPositiveButton("Reparar", (dialog, which) -> startRepairNow(manifest))
                .setNegativeButton("Agora não", (dialog, which) -> dialog.dismiss())
                .show();
    }

    private void startRepairNow(LauncherManifest manifest) {
        DataDownloadService.startRepair(this, manifest);
        // Avisa a tela de download que o reparo ja arrancou: sem isso a
        // guarda do onCreate dela poderia arrancar o pipeline normal junto
        // com o de reparo (dois pipelines ao mesmo tempo).
        Intent intent = new Intent(this, DataDownloadActivity.class);
        intent.putExtra(DataDownloadActivity.EXTRA_REPAIR_STARTED, true);
        startActivity(intent);
        finish();
    }

    private void showNoSpaceDialog(long neededBytes, long freeBytes) {
        new AlertDialog.Builder(this)
                .setTitle("Sem espaço livre suficiente")
                .setMessage("Para reparar os dados do jogo precisa de "
                        + PersianUtils.formatBytes(neededBytes) + " livres a mais, mas o celular só tem "
                        + PersianUtils.formatBytes(freeBytes) + " livres.\n\n"
                        + "Libere espaço (apague fotos, vídeos ou aplicativos que não usa) "
                        + "e tente de novo. O reparo não foi iniciado.")
                .setCancelable(false)
                .setPositiveButton("Voltar", (dialog, which) -> dialog.dismiss())
                .show();
    }
}
