package com.glory.launcher.util;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.glory.Config;
import com.glory.Utils;
import com.glory.game.BuildConfig;
import com.glory.launcher.activities.DataDownloadActivity;
import com.glory.launcher.activities.ForceUpdateActivity;
import com.glory.launcher.activities.MainActivity;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.network.model.LauncherManifest;

import java.io.File;

import es.dmoral.toasty.Toasty;

public class GameLaunchHelper {

    private static final String TAG = "GameLaunchHelper";

    /** Evita dois fluxos de patch/lancamento ao mesmo tempo (toque duplo
     *  no botao de jogar enquanto o patch de veiculos aplica). */
    private static volatile boolean vehiclePatchFlowRunning = false;

    public interface OnNicknameUpdatedListener {
        void onNicknameUpdated(String newNickname);
    }

    public static void executePlayFlow(Activity activity, int serverId, OnNicknameUpdatedListener nickListener) {
        if (activity == null || activity.isFinishing()) return;

        // 1. Data Gate — INCOMPLETO também bloqueia: entrar no jogo com
        // dados parciais (ex.: só o OBB principal extraído) faz o SAMP
        // fechar ao entrar. O diálogo leva ao download, que retoma.
        MainActivity.GameDataStatus status = MainActivity.evaluateGameDataStatus(activity);
        // v1.17: permissao revogada nao e dado perdido. Fluxo em portugues
        // pedindo a permissao de novo, SEM botao de baixar.
        if (status == MainActivity.GameDataStatus.NO_PERMISSION) {
            new AlertDialog.Builder(activity)
                .setTitle("Seus dados continuam no celular")
                .setMessage("O Nexus perdeu a permissão de acesso a todos os arquivos "
                        + "(acontece ao desinstalar e instalar de novo). Os dados do jogo "
                        + "continuam no celular, só estão invisíveis para o launcher.\n\n"
                        + "Ative \"Permitir acesso a todos os arquivos\" para o Nexus e "
                        + "volte: ele encontra os dados sozinho, sem baixar nada de novo.")
                .setPositiveButton("Abrir permissões", (dialog, which) -> {
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            android.content.Intent intent = new android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(android.net.Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(intent);
                        } else {
                            activity.startActivity(new android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + activity.getPackageName())));
                        }
                    } catch (Exception ignored) {}
                })
                .setNegativeButton("Cancelar", null)
                .show();
            return;
        }
        if (status == MainActivity.GameDataStatus.MISSING
                || status == MainActivity.GameDataStatus.INCOMPLETE) {
            new AlertDialog.Builder(activity)
                .setTitle("Dados do jogo não encontrados")
                .setMessage("Para entrar no jogo, primeiro é preciso instalar os dados do jogo.")
                .setPositiveButton("Baixar dados do jogo", (dialog, which) -> {
                    activity.startActivity(new Intent(activity, DataDownloadActivity.class));
                })
                .setNegativeButton("Cancelar", null)
                .show();
            return;
        }

        // 2. Forced Update Gate
        LauncherManifest manifest = ManifestManager.getInstance().getManifest(activity);
        if (manifest != null && manifest.getLauncher() != null) {
            int remoteVerCode = manifest.getLauncher().getVersionCode();
            int currentVerCode = BuildConfig.VERSION_CODE;
            // Só força quando o remoto é MAIS NOVO (ver MainActivity:
            // "!=" forçava downgrade quando o manifest remoto estava velho).
            if (remoteVerCode > 0 && remoteVerCode > currentVerCode) {
                if (BuildConfig.DEBUG) {
                    Log.i(TAG, "Forced update check (DEBUG build, not blocking): " + remoteVerCode + " vs " + currentVerCode);
                } else {
                    Intent updateIntent = new Intent(activity, ForceUpdateActivity.class);
                    updateIntent.putExtra(ForceUpdateActivity.EXTRA_APK_URL, manifest.getLauncher().getApkUrl());
                    updateIntent.putExtra(ForceUpdateActivity.EXTRA_REMOTE_VERSION_NAME, manifest.getLauncher().getVersionName());
                    updateIntent.putExtra(ForceUpdateActivity.EXTRA_REMOTE_VERSION_CODE, remoteVerCode);
                    updateIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    activity.startActivity(updateIntent);
                    activity.finish();
                    return;
                }
            }
        }

        // 3. Nickname Validation Gate
        String nickname = NicknameHelper.getNickname(activity);
        NicknameHelper.ValidationResult val = NicknameHelper.validateNickname(activity, nickname);
        if (!val.isValid) {
            Toasty.warning(activity, val.errorMessage, Toast.LENGTH_LONG).show();
            NicknameHelper.showEditNicknameDialog(activity, newNickname -> {
                if (nickListener != null) {
                    nickListener.onNicknameUpdated(newNickname);
                }
            });
            return;
        }

        // 4. Veiculos brasileiros do Nexus (v1.15): garante o patch no
        // gta3.img antes de lancar. Ja aplicado = conferencia rapida em
        // thread de fundo e lanca; primeira vez = dialogo de espera
        // enquanto o rebuild roda em fundo. Falha do patch NUNCA trava o
        // jogador: o jogo abre com os modelos originais.
        launchWithVehiclePatch(activity, serverId);
    }

    private static void launchWithVehiclePatch(final Activity activity, final int serverId) {
        if (vehiclePatchFlowRunning) return;
        vehiclePatchFlowRunning = true;
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final File gameDir = new File(Config.GAME_PATH);

        new Thread(() -> {
            final boolean needsPatch = VehiclePatcher.needsPatch(activity, gameDir);
            mainHandler.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    vehiclePatchFlowRunning = false;
                    return;
                }
                if (!needsPatch) {
                    vehiclePatchFlowRunning = false;
                    Utils.handleServerPlay(activity, activity, serverId);
                    return;
                }
                final AlertDialog dialog = new AlertDialog.Builder(activity)
                        .setTitle("Veículos brasileiros do Nexus")
                        .setMessage("Instalando a moto e o carro brasileiros do Nexus...\n"
                                + "Isso acontece uma vez só e não baixa nada.")
                        .setCancelable(false)
                        .show();
                new Thread(() -> {
                    final VehiclePatcher.Result result =
                            VehiclePatcher.ensurePatch(activity, gameDir);
                    mainHandler.post(() -> {
                        vehiclePatchFlowRunning = false;
                        try {
                            dialog.dismiss();
                        } catch (Exception ignored) {
                        }
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (result == VehiclePatcher.Result.SKIPPED_NO_SPACE) {
                            Toasty.warning(activity,
                                    "Sem espaço no celular para instalar a moto e o carro "
                                            + "brasileiros: libere uns 300 MB e entre de novo. "
                                            + "O jogo abre normal, com os veículos antigos.",
                                    Toast.LENGTH_LONG).show();
                        } else if (result == VehiclePatcher.Result.FAILED) {
                            Toasty.warning(activity,
                                    "Não deu para instalar os veículos brasileiros agora; "
                                            + "o jogo abre normal.",
                                    Toast.LENGTH_LONG).show();
                        }
                        Utils.handleServerPlay(activity, activity, serverId);
                    });
                }).start();
            });
        }).start();
    }
}
