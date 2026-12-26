package com.glory.game;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

import com.joom.paranoid.Obfuscate;
import com.glory.game.ui.AttachEdit;
import com.glory.game.ui.CustomKeyboard;
import com.glory.game.ui.LoadingScreen;
import com.glory.game.ui.dialog.DialogManager;
import com.glory.launcher.util.SignatureChecker;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

@Obfuscate
public class SAMP extends GTASA implements CustomKeyboard.InputListener, HeightProvider.HeightListener {
    private static final String TAG = "SAMP";
    private static SAMP instance;

    private CustomKeyboard mKeyboard;
    private DialogManager mDialog;
    private HeightProvider mHeightProvider;

    private AttachEdit mAttachEdit;
    private LoadingScreen mLoadingScreen;

    private boolean isInitializing = false;
    private boolean isInitialized = false;
    private Handler mHandler = new Handler();

    public native void sendDialogResponse(int i, int i2, int i3, byte[] str);

    public static SAMP getInstance() {
        return instance;
    }

    private void hideTab() {
    }

    private void setTab(int id, String name, int score, int ping) {
    }

    private void clearTab() {
    }

    private void showLoadingScreen() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mLoadingScreen != null) {
                    mLoadingScreen.show();
                    mHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (mLoadingScreen != null && mLoadingScreen.isVisible()) {
                                mLoadingScreen.hide();
                            }
                        }
                    }, 50000);
                }
            }
        });
    }

    private void setLoadingText(String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mLoadingScreen != null) {
                    mLoadingScreen.setLoadingText(text);
                }
            }
        });
    }

    private void hideLoadingScreen() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mLoadingScreen != null && mLoadingScreen.isVisible()) {
                    mLoadingScreen.hide();
                }
            }
        });
    }

    public void setPauseState(boolean pause) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (pause) {
                    if (mDialog != null) {
                        mDialog.hideWithoutReset();
                    }
                    if (mAttachEdit != null) {
                        mAttachEdit.hideWithoutReset();
                    }
                } else {
                    if (mDialog != null && mDialog.isShow) {
                        mDialog.showWithOldContent();
                    }
                    if (mAttachEdit != null && mAttachEdit.isShow) {
                        mAttachEdit.showWithoutReset();
                    }
                }
            }
        });
    }

    public void exitGame() {
        finishAndRemoveTask();
        System.exit(0);
    }

    public void showDialog(int dialogId, int dialogTypeId, byte[] bArr, byte[] bArr2, byte[] bArr3, byte[] bArr4) {
        final String caption = new String(bArr, StandardCharsets.UTF_8);
        final String content = new String(bArr2, StandardCharsets.UTF_8);
        final String leftBtnText = new String(bArr3, StandardCharsets.UTF_8);
        final String rightBtnText = new String(bArr4, StandardCharsets.UTF_8);
        runOnUiThread(() -> {
            if (mDialog == null) return;
            // dialogid -1 = servidor fechando: esconde, nao abre em branco.
            if (dialogId < 0) {
                mDialog.Hide();
                return;
            }
            this.mDialog.show(dialogId, dialogTypeId, caption, content, leftBtnText, rightBtnText);
        });
    }

    private native void onInputEnd(byte[] str);
    private native void onInputCancel();

    @Override
    public void OnInputCancel() {
        try {
            onInputCancel();
        } catch (UnsatisfiedLinkError e) {
            Log.e(TAG, e.getMessage());
        }
    }

    @Override
    public void OnInputEnd(String str) {
        byte[] toReturn = null;
        try {
            toReturn = str.getBytes("windows-1252");
        } catch (UnsupportedEncodingException e) {
        }

        try {
            onInputEnd(toReturn);
        } catch (UnsatisfiedLinkError e5) {
            Log.e(TAG, e5.getMessage());
        }
    }

    private void showKeyboard() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Log.d("AXL", "showKeyboard()");
                if (mKeyboard != null) {
                    mKeyboard.ShowInputLayout();
                }
            }
        });
    }

    private void hideKeyboard() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mKeyboard != null) {
                    mKeyboard.HideInputLayout();
                }
            }
        });
    }

    private void showEditObject() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mAttachEdit != null) {
                    mAttachEdit.show();
                }
            }
        });
    }

    private void hideEditObject() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mAttachEdit != null) {
                    mAttachEdit.hide();
                }
            }
        });
    }

    private void setFullScreenMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );

        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        );

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams params = getWindow().getAttributes();
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(params);
        }
    }

    private void performRealSampInitialization() {
        if (isInitializing || isInitialized) {
            return;
        }

        isInitializing = true;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Log.d(TAG, "Loading...");

                    Log.d(TAG, "Loading...");
                    // v1.16: sleep removido (nao fazia nada).

                    // NÃO chamar initializeSAMP() aqui de novo: o onCreate já
                    // chama direto (é só `new CJavaWrapper`, que guarda os
                    // method IDs). A segunda chamada criava um segundo
                    // CJavaWrapper, vazava o GlobalRef do primeiro e trocava
                    // o pJavaWrapper nativo no meio do jogo.
                    Log.d(TAG, "Loading...");

                    // v1.16: sleep removido (nao fazia nada).

                    Log.d(TAG, "Loading...");
                    Thread.sleep(0);

                    Log.d(TAG, "Loading...");
                    Thread.sleep(0);

                    Log.d(TAG, "Loading");
                    isInitialized = true;

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            getSharedPreferences("game_prefs", MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("hud_shown", true)
                                    .apply();
                        }
                    });

                } catch (InterruptedException e) {
                    Log.e(TAG, "Ð˜Ð½Ð¸Ñ†Ð¸Ð°Ð»Ð¸Ð·Ð°Ñ†Ð¸Ñ Ð¿Ñ€ÐµÑ€Ð²Ð°Ð½Ð°: " + e.getMessage());
                } catch (Exception e) {
                    Log.e(TAG, "Initialization error: " + e.getMessage());
                } finally {
                    isInitializing = false;
                }
            }
        }).start();
    }

    // Crash 2026-12-10 ("Entrando no jogo..." -> app fecha sem mensagem):
    // um crash Java aqui morria sem deixar rastro no celular. Grava o
    // stack trace em crash_java.txt (pasta do app + NexusMobile), que o
    // Isaque consegue mandar pelo gerenciador de arquivos, sem PC.
    // Crash NATIVO (SIGSEGV no libGTASA) já vai para diag_log.txt pelo
    // Diag_Init (main.cpp JNI_OnLoad) — este handler é só o lado Java.
    private void installCrashLogHandler() {
        final Thread.UncaughtExceptionHandler prev =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                String text = "=== Nexus crash (Java) ===\n"
                        + new java.util.Date().toString() + "\n"
                        + Log.getStackTraceString(throwable) + "\n";
                try {
                    java.io.File dir = getExternalFilesDir(null);
                    if (dir != null) {
                        java.io.FileWriter w =
                                new java.io.FileWriter(new java.io.File(dir, "crash_java.txt"), true);
                        w.write(text);
                        w.close();
                    }
                } catch (Exception ignored) {
                }
                try {
                    java.io.FileWriter w2 = new java.io.FileWriter(
                            new java.io.File("/storage/emulated/0/NexusMobile/crash_java.txt"), true);
                    w2.write(text);
                    w2.close();
                } catch (Exception ignored) {
                }
            } catch (Exception ignored) {
            }
            if (prev != null) {
                prev.uncaughtException(thread, throwable);
            }
        });
    }

    // Crash 2026-12-10 (v1.5, diag_log.txt): SIGSEGV em CText::Load porque
    // text/*.gxt não existe na pasta do jogo. Os .gxt vêm dentro do APK do
    // GTA (assets/Text/) e também já vêm dentro do próprio APK do launcher,
    // mas nunca eram copiados para a pasta do jogo. O mesmo vale para os
    // outros arquivos que só existem no APK (script, ShopUVs, fontes, xml).
    // Copia tudo o que faltar, sem sobrescrever nada que o OBB já trouxe.
    // Asset ausente no APK = pula, não é falha. Roda em todo "Entrar no
    // jogo", então quem já baixou os dados (como o Isaque) se conserta sem
    // baixar 1,7 GB de novo.
    // Crash 2026-12-10 (v1.6, novo diag_log.txt): o jogo passou do CText e
    // quebrou em cHandlingDataMgr::LoadHandlingData. O hook NvFOpen
    // (hooks.cpp) redireciona 7 arquivos para a pasta SAMP/, que NUNCA
    // existiu no celular: o download de game.zip que a fornecia morreu com
    // a API antiga do launcher. Esta versão cria os 7 arquivos SAMP/ a
    // partir do que já existe no aparelho (OBB extraído + assets do APK),
    // sem baixar nada. Também copia os .gxt em maiúsculo (TEXT/AMERICAN.GXT)
    // porque as strings do libGTASA.so estão em maiúsculo, e fontes
    // arial.ttf/arial_bold.ttf (materialtextgenerator as lê de fonts/).
    // Crash 2026-12-10 (v1.7, vídeo 1): o jogo abre a intro do MODO
    // HISTÓRIA ("Francis INTL. Airport, Liberty City, 1992") e trava na
    // tela preta — nunca chega ao login do SA-MP. Causa: o SAMP/main.scm
    // que a v1.7 copiava era o mainV1.scm do APK do GTA, que é o script
    // do modo história (3,1 MB). O script certo do SA-MP (~95 KB) é
    // procurado em copySampScript (assets/samp/ ou pasta SAMP/ de outro
    // launcher no aparelho). Também copia models/cutscene.img do OBB
    // (estava em texdb/cutscene.img), sem o qual a intro fica preta.
    // Tudo o que é copiado fica registrado em NexusMobile/copy_log.txt.
    private StringBuilder copyLog = new StringBuilder();

    private void copyMissingApkFiles() {
        String base;
        try {
            base = GetGameBaseDirectory();
        } catch (Exception e) {
            Log.e(TAG, "copyMissingApkFiles: sem pasta do jogo: " + e);
            return;
        }
        if (base == null || base.isEmpty()) {
            return;
        }
        File baseDir = new File(base);
        copyLog.setLength(0);
        copyLog.append("Nexus copy_log ").append(new java.util.Date().toString()).append("\n");
        copyLog.append("pasta do jogo: ").append(base).append("\n");
        // .gxt nos dois casos: o nome exato da pasta que o nativo espera
        // (minúsculo ou maiúsculo) não dá para confirmar sem o teste.
        copyAssetDir("Text", new File(baseDir, "text"));
        copyAssetDir("Text", new File(baseDir, "Text"));
        copyUpperGxt(baseDir);
        copyAssetDir("data", new File(baseDir, "data"));
        // v1.28: os .cfg de toque PADRAO voltam ao original do GTA
        // (joystick/botoes iguais aos outros launchers). Versoes
        // antigas copiaram o layout Nexus p/ a pasta do jogo e o
        // copyAssetDir nunca sobrescrevia (so copia se faltar), entao
        // o layout velho ficava para sempre -- inclusive o PED_MOVE
        // menor/deslocado. Sobrescreve so os arquivos de PADRAO;
        // TouchDefaultPhoneWidescreen2.cfg e o layout personalizado
        // do jogador e NAO e tocado.
        String[] touchDefaults = {
                "TouchDefaultPhone3x2.cfg",
                "TouchDefaultPhoneWidescreen.cfg",
                "TouchDefaultTablet4x3.cfg",
                "TouchDefaultTabletWidescreen.cfg",
                "360Default1280x720.cfg",
                "360Default960x720.cfg"
        };
        for (String cfg : touchDefaults) {
            copyAssetFileOverwrite("data/" + cfg, new File(new File(baseDir, "data"), cfg));
        }
        copyAssetDir("Fonts", new File(baseDir, "Fonts"));
        copyAssetDir("Textures/fonts", new File(baseDir, "Textures/fonts"));
        copyAssetDir("xml", new File(baseDir, "xml"));
        copyAssetFile("audio/audio_data.xml", new File(baseDir, "audio/audio_data.xml"));
        copyAssetFile("scache.txt", new File(baseDir, "scache.txt"));
        copyAssetFile("assetfile.txt", new File(baseDir, "assetfile.txt"));
        copySampFiles(baseDir);
        // O gta.dat lista MODELS\CUTSCENE.IMG, que não existe em models/
        // — o arquivo está em texdb/cutscene.img dentro do OBB. Sem ele a
        // intro do modo história (e qualquer cutscene) fica na tela preta.
        copyDiskFile(new File(baseDir, "texdb/cutscene.img"),
                new File(new File(baseDir, "models"), "cutscene.img"));
        copyAssetFile("Fonts/HELVETICANEUELT-MEDIUMCOND.TTF", new File(baseDir, "fonts/arial.ttf"));
        copyAssetFile("Fonts/HELVETICANEUELT-MEDIUMCOND.TTF", new File(baseDir, "fonts/arial_bold.ttf"));
        writeCopyLog(baseDir);
    }

    // Arquivos que o hook NvFOpen redireciona para SAMP/ (hooks.cpp:3391+):
    // main.scm, script.img, peds.ide, vehicles.ide, gta.dat, handling.cfg,
    // weapon.dat. Fontes: OBB já extraído em data/ e assets do APK.
    // O main.scm e o script.img têm tratamento próprio (copySampScript),
    // porque o script do APK do GTA é o do MODO HISTÓRIA (ver abaixo).
    private void copySampFiles(File baseDir) {
        File sampDir = new File(baseDir, "SAMP");
        copySampScript(baseDir, sampDir);
        // O gta.dat do OBB também lista DATA\SCRIPT\SCRIPT.IMG (sem V1) —
        // esse pedido NÃO casa o redirect do hook (só SCRIPTV1.IMG), então
        // o arquivo precisa existir no caminho padrão.
        copyAssetFile("data/script/scriptv1.img",
                new File(new File(baseDir, "data/script"), "script.img"));
        copyDiskFile(new File(baseDir, "data/gta.dat"), new File(sampDir, "gta.dat"));
        copyDiskFile(new File(baseDir, "data/peds.ide"), new File(sampDir, "peds.ide"));
        copyDiskFile(new File(baseDir, "data/vehicles.ide"), new File(sampDir, "vehicles.ide"));
        copyDiskFile(new File(baseDir, "data/weapon.dat"), new File(sampDir, "weapon.dat"));
        copyDiskFile(new File(baseDir, "data/handling.cfg"), new File(sampDir, "handling.cfg"));
        copyAssetFile("data/handling.cfg", new File(sampDir, "handling.cfg"));
    }

    // CAUSA RAIZ DO NEXUS NÃO ABRIR (vídeo 1, 10/12 14:35): o jogo abre a
    // intro do MODO HISTÓRIA ("Francis INTL. Airport, Liberty City,
    // 1992") e trava na tela preta. O script que o jogo roda é o
    // SAMP/main.scm (o hook redireciona mainV1.scm para lá), mas a v1.7
    // copiava o mainV1.scm do APK do GTA — que é o script do modo
    // história (3,1 MB, sem nada de SA-MP). O script certo do SA-MP
    // (main.scm ~95 KB + script.img ~180 KB) vem no pacote de "game
    // files" do SA-MP mobile. Procura ele nesta ordem:
    // (1) assets/samp/ dentro do próprio APK do launcher (quando o
    // arquivo correto for incluído); (2) pasta SAMP/ de outro
    // launcher/jogo já instalado no celular (SAMP Launcher Unity, GTA
    // original, pasta SAMP/ ou GTA/); (3) só como último recurso, o
    // mainV1.scm do APK (modo história — o jogo abre a intro e trava).
    // Se já existir um script do modo história (arquivo grande, da v1.7),
    // ele é removido quando uma fonte correta aparece. Tudo fica no
    // copy_log.txt.
    private void copySampScript(File baseDir, File sampDir) {
        File destScm = new File(sampDir, "main.scm");
        File destImg = new File(sampDir, "script.img");
        if (destScm.exists() && destScm.length() > 1000000) {
            copyLog.append("main.scm: era o script do modo historia (stock, ")
                    .append(String.valueOf(destScm.length()))
                    .append(" bytes), removido\n");
            destScm.delete();
        }
        if (destImg.exists() && destImg.length() > 300000) {
            copyLog.append("script.img: era o do modo historia (stock, ")
                    .append(String.valueOf(destImg.length()))
                    .append(" bytes), removido\n");
            destImg.delete();
        }
        // 1. Arquivos corretos embutidos no APK do launcher (assets/samp/).
        // v1.9 (endurecimento): SEMPRE sobrescreve — apaga o destino
        // antes de copiar, para nenhum resto da v1.7 sobreviver (mesmo
        // um main.scm/script.img pequeno ou corrompido).
        copyAssetFileOverwrite("samp/main.scm", destScm);
        copyAssetFileOverwrite("samp/script.img", destImg);
        copyAssetFileOverwrite("samp/SAMP.ide", new File(sampDir, "SAMP.ide"));
        // 2. Pasta SAMP/ de outro jogo/launcher já instalado no aparelho.
        // Só aceita arquivo pequeno (o script do SA-MP tem ~95 KB e o
        // script.img ~180 KB); arquivo grande é o do modo história.
        String[] otherBases = {
                "/storage/emulated/0/Android/data/com.sampunity.game/files/",
                "/storage/emulated/0/Android/data/com.rockstargames.gtasa/files/",
                "/storage/emulated/0/SAMP/",
                "/storage/emulated/0/SAMP/files/",
                "/storage/emulated/0/GTA/",
                "/storage/emulated/0/GTA/files/"
        };
        for (String other : otherBases) {
            File otherBase = new File(other);
            if (otherBase.getAbsolutePath().equals(baseDir.getAbsolutePath())) {
                continue;
            }
            if (!destScm.exists()) {
                copySmallDiskFile(new File(otherBase, "SAMP/main.scm"), destScm, 1000000);
            }
            if (!destImg.exists()) {
                copySmallDiskFile(new File(otherBase, "SAMP/script.img"), destImg, 300000);
            }
            File destIde = new File(sampDir, "SAMP.ide");
            if (!destIde.exists()) {
                copyDiskFile(new File(otherBase, "SAMP/SAMP.ide"), destIde);
            }
            if (destScm.exists() && destImg.exists()) {
                break;
            }
        }
        // 3. Último recurso: o script do APK do GTA (modo história).
        copyAssetFile("data/script/mainV1.scm", destScm);
        copyAssetFile("data/script/scriptv1.img", destImg);
    }

    // v1.9 (endurecimento): copia do asset SEMPRE sobrescrevendo o
    // destino (apaga antes de copiar), para nenhum resto da v1.7
    // sobreviver. Só apaga o destino se o asset existir de verdade no
    // APK; se o asset não existir, o destino fica intacto para os
    // passos 2 e 3 usarem.
    private void copyAssetFileOverwrite(String assetPath, File dest) {
        InputStream probe = null;
        try {
            probe = getAssets().open(assetPath);
        } catch (IOException e) {
            copyLog.append(assetPath).append(": asset ausente no APK, destino mantido\n");
            return;
        } finally {
            try {
                if (probe != null) {
                    probe.close();
                }
            } catch (IOException ignored) {
            }
        }
        // v1.28 ciclo2: copia p/ temporario e so troca no fim. Antes
        // apagava o destino primeiro: falha no meio (disco cheio)
        // deixava o jogo sem o .cfg/script que estava bom.
        File tmpDest = new File(dest.getParentFile(), dest.getName() + ".nexus_tmp");
        if (tmpDest.exists()) tmpDest.delete();
        copyAssetFile(assetPath, tmpDest);
        if (!tmpDest.exists() || tmpDest.length() == 0) {
            copyLog.append(dest.getName()).append(": copia falhou, destino mantido\n");
            if (tmpDest.exists()) tmpDest.delete();
            return;
        }
        if (dest.exists()) dest.delete();
        if (!tmpDest.renameTo(dest)) {
            copyLog.append(dest.getName()).append(": rename falhou\n");
            tmpDest.delete();
        }
    }

    // Como copyDiskFile, mas só copia se o arquivo de origem for pequeno
    // (tamanho máximo em bytes): o script do SA-MP é pequeno; o do modo
    // história é grande e não serve.
    private void copySmallDiskFile(File src, File dest, long maxBytes) {
        if (dest.exists()) {
            return;
        }
        if (!src.exists()) {
            copyLog.append(src.getPath()).append(": origem ausente\n");
            return;
        }
        if (src.length() > maxBytes) {
            copyLog.append(src.getPath()).append(": ignorado, tamanho ")
                    .append(String.valueOf(src.length()))
                    .append(" (parece o do modo historia)\n");
            return;
        }
        copyDiskFile(src, dest);
    }

    // .gxt em maiúsculo: as strings do libGTASA.so são AMERICAN.GXT etc.
    private void copyUpperGxt(File baseDir) {
        String[] names;
        try {
            names = getAssets().list("Text");
        } catch (IOException e) {
            return;
        }
        if (names == null) {
            return;
        }
        for (String name : names) {
            copyAssetFile("Text/" + name,
                    new File(baseDir, "TEXT/" + name.toUpperCase(Locale.ROOT)));
        }
    }

    private void copyDiskFile(File src, File dest) {
        // Ciclo2: destino vazio e resto de copia morta, nao arquivo bom.
        if (dest.exists() && dest.length() == 0) dest.delete();
        if (dest.exists()) {
            copyLog.append(src.getName()).append(" -> SAMP: ja existia\n");
            return;
        }
        if (!src.exists()) {
            copyLog.append(src.getName()).append(" -> SAMP: origem ausente\n");
            return;
        }
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(src);
            File parent = dest.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
            out.flush();
            copyLog.append(src.getName()).append(" -> SAMP: copiado do disco\n");
            Log.i(TAG, "copyMissingApkFiles: copiado do disco " + src);
        } catch (IOException e) {
            copyLog.append(src.getName()).append(" -> SAMP: erro: ").append(e.getMessage()).append("\n");
            Log.w(TAG, "copyMissingApkFiles: não copiou do disco " + src + ": " + e.getMessage());
            if (dest.exists()) {
                dest.delete();
            }
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (IOException ignored) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    private void writeCopyLog(File baseDir) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(new File(baseDir, "copy_log.txt"), false);
            out.write(copyLog.toString().getBytes("UTF-8"));
            out.flush();
        } catch (Exception ignored) {
        } finally {
            try {
                if (out != null) {
                    out.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    private void appendCopyLog(File baseDir, String line) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(new File(baseDir, "copy_log.txt"), true);
            out.write((line + "\n").getBytes("UTF-8"));
            out.flush();
        } catch (Exception ignored) {
        } finally {
            try {
                if (out != null) {
                    out.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    private void copyAssetDir(String assetDir, File destDir) {
        String[] names;
        try {
            names = getAssets().list(assetDir);
        } catch (IOException e) {
            return;
        }
        if (names == null || names.length == 0) {
            return;
        }
        for (String name : names) {
            String assetPath = assetDir + "/" + name;
            File dest = new File(destDir, name);
            // Subpasta: desce um nível (ex.: data/script/).
            try {
                String[] sub = getAssets().list(assetPath);
                if (sub != null && sub.length > 0) {
                    copyAssetDir(assetPath, dest);
                    continue;
                }
            } catch (IOException ignored) {
            }
            copyAssetFile(assetPath, dest);
        }
    }

    private void copyAssetFile(String assetPath, File dest) {
        if (dest.exists() && dest.length() == 0) dest.delete();
        if (dest.exists()) {
            copyLog.append(assetPath).append(": ja existia\n");
            return;
        }
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = getAssets().open(assetPath);
            File parent = dest.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
            out.flush();
            copyLog.append(assetPath).append(": copiado\n");
            Log.i(TAG, "copyMissingApkFiles: copiado " + assetPath);
        } catch (IOException e) {
            // Asset ausente no APK ou falha de escrita: apaga parcial e
            // deixa o pré-voo avisar, em vez de travar o jogo aqui.
            copyLog.append(assetPath).append(": nao copiou: ").append(e.getMessage()).append("\n");
            Log.w(TAG, "copyMissingApkFiles: não copiou " + assetPath + ": " + e.getMessage());
            if (dest.exists()) {
                dest.delete();
            }
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (IOException ignored) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (IOException ignored) {
            }
        }
    }

    // Pré-voo (crash 2026-12-10): arquivos que o jogo PRECISA no
    // armazenamento e que a checagem "Dados encontrados" não verifica (ela
    // só olha se as pastas anim/, data/ e models/ existem). Sem um deles o
    // libGTASA.so morre em SIGSEGV nativo na tela de loading, sem mensagem.
    // Aborta aqui com aviso claro em vez de fechar sem explicação.
    private String findMissingGameFile() {
        String base;
        try {
            base = GetGameBaseDirectory();
        } catch (Exception e) {
            return null;
        }
        if (base == null || base.isEmpty()) {
            return null;
        }
        String[] required = {
                "data/gta.dat",
                "texdb/gta3.img",
                "anim/cuts.img",
                "audio/SFX/GENRL.osw",
                "text/american.gxt",
                "data/script/mainV1.scm",
                "SAMP/main.scm",
                "SAMP/script.img",
                "SAMP/peds.ide",
                "SAMP/vehicles.ide",
                "SAMP/weapon.dat",
                "SAMP/handling.cfg",
                "SAMP/gta.dat",
                "models/cutscene.img"
        };
        for (String rel : required) {
            if (!new File(base, rel).exists()) {
                return rel;
            }
        }
        return null;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.i(TAG, "**** onCreate");

        installCrashLogHandler();

        setFullScreenMode();

        super.onCreate(savedInstanceState);

        // Crash 2026-12-10 (v1.5): o jogo fechava em SIGSEGV em CText::Load
        // porque text/*.gxt não existe na pasta do jogo — os OBBs não trazem
        // .gxt nenhum e o launcher nunca copiava os que já vêm dentro do
        // próprio APK (assets/Text/). Copia os arquivos que só existem no
        // APK para a pasta do jogo, só se faltarem (nunca sobrescreve o OBB).
        // Depois da cópia o pré-voo confere de novo: se ainda faltar algo,
        // mostra o aviso em vez de deixar fechar sem explicação.
        copyMissingApkFiles();

        String missingFile = findMissingGameFile();
        if (missingFile != null) {
            Log.e(TAG, "Dados do jogo incompletos, falta: " + missingFile);
            try {
                appendCopyLog(new File(GetGameBaseDirectory()), "pre-voo: FALTA " + missingFile);
            } catch (Exception ignored) {
            }
            Toast.makeText(this,
                    "Dados do jogo incompletos (falta " + missingFile
                            + "). Baixe os dados do jogo novamente.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        try {
            appendCopyLog(new File(GetGameBaseDirectory()), "pre-voo: OK");
        } catch (Exception ignored) {
        }

        // A checagem estava invertida: isSignatureValid() devolve true quando a
        // assinatura confere (e sempre true quando nenhuma assinatura esperada
        // está configurada), então o jogo era bloqueado SEMPRE. Só bloqueia
        // quando a assinatura NÃO é válida.
        if (!SignatureChecker.isSignatureValid(this, getPackageName())) {
            Toast.makeText(this, "Abra o jogo pelo Nexus original", Toast.LENGTH_LONG).show();
            finish(); // ciclo2: sem finish ficava tela preta presa
            return;
        }

        mKeyboard = new CustomKeyboard(this);
        mDialog = new DialogManager(this);
        // v1.19 (bug raiz do login impossivel no teste 2026-12-13): o
        // HeightProvider existia mas NUNCA era criado e onHeightChanged
        // estava vazio -- o teclado do sistema abria por cima do dialogo
        // de login (campo de senha e botao escondidos atras do teclado)
        // e da barra de chat. Agora a altura do teclado e medida e
        // repassada para o dialogo e para a barra subirem acima dele.
        try {
            mHeightProvider = new HeightProvider(this);
            mHeightProvider.setHeightListener(this);
            mHeightProvider.init(getWindow().getDecorView());
        } catch (Throwable t) {
            Log.e(TAG, "HeightProvider falhou: " + t);
        }
        mAttachEdit = new AttachEdit(this);
        mLoadingScreen = new LoadingScreen(this);

        instance = this;

        showLoadingScreen();

        performRealSampInitialization();

        try {
            initializeSAMP();
        } catch (Throwable t) {
            // Antes só pegava UnsatisfiedLinkError e CONTINUAVA com o
            // pJavaWrapper nativo nulo — o jogo depois morria em SIGSEGV
            // sem mensagem. Se a ponte nativa não subiu, o jogo não tem
            // como funcionar: avisa e sai, com o erro registrado.
            Log.e(TAG, "initializeSAMP falhou: " + t);
            Toast.makeText(this,
                    "Não foi possível iniciar o jogo. Feche e abra o Nexus de novo.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
    }

    private native void initializeSAMP();

    @Override
    public void onStart() {
        Log.i(TAG, "**** onStart");
        super.onStart();
    }

    @Override
    public void onRestart() {
        Log.i(TAG, "**** onRestart");
        super.onRestart();
    }

    @Override
    public void onResume() {
        Log.i(TAG, "**** onResume");
        super.onResume();

        setFullScreenMode();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            );
        }
    }

    public native void onEventBackPressed();

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        onEventBackPressed();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // v1.24: sem chamar onEventBackPressed aqui -- o super ja
        // dispara onBackPressed, e o voltar fechava duas vezes.
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onPause() {
        Log.i(TAG, "**** onPause");
        super.onPause();
    }

    @Override
    public void onStop() {
        Log.i(TAG, "**** onStop");
        super.onStop();
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "**** onDestroy");
        super.onDestroy();

        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }

        if (mLoadingScreen != null) {
            mLoadingScreen.destroy();
        }

        instance = null;
    }

    @Override
    public void onHeightChanged(int orientation, int height) {
        // v1.19: repassa a altura do teclado (antes vazio: dialogo de
        // login e barra de chat ficavam atras do teclado).
        if (height < 0) height = 0;
        try {
            if (mDialog != null) mDialog.onHeightChanged(height);
        } catch (Throwable ignored) {}
        try {
            if (mKeyboard != null) mKeyboard.onHeightChanged(height);
        } catch (Throwable ignored) {}
    }
}