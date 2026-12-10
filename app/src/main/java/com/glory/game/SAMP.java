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
            if (mDialog != null) {
                this.mDialog.show(dialogId, dialogTypeId, caption, content, leftBtnText, rightBtnText);
            }
        });
    }

    private native void onInputEnd(byte[] str);

    @Override
    public void OnInputEnd(String str) {
        byte[] toReturn = null;
        try {
            toReturn = str.getBytes("windows-1251");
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
                    Thread.sleep(25000);

                    // NÃO chamar initializeSAMP() aqui de novo: o onCreate já
                    // chama direto (é só `new CJavaWrapper`, que guarda os
                    // method IDs). A segunda chamada criava um segundo
                    // CJavaWrapper, vazava o GlobalRef do primeiro e trocava
                    // o pJavaWrapper nativo no meio do jogo.
                    Log.d(TAG, "Loading...");

                    Thread.sleep(25000);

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

    // Pré-voo (crash 2026-12-10): arquivos que o jogo PRECISA no
    // armazenamento e que a checagem "Dados encontrados" não verifica (ela
    // só olha se as pastas anim/, data/ e models/ existem). Sem um deles o
    // libGTASA.so morre em SIGSEGV nativo na tela de loading, sem mensagem.
    // Aborta aqui com aviso claro em vez de fechar sem explicação.
    // (Os arquivos de script mainV1.scm/scriptv1.img NÃO entram aqui: o
    // jogo os lê dos assets do APK via AAssetManager, e eles estão no APK.)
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
                "audio/SFX/GENRL.osw"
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

        String missingFile = findMissingGameFile();
        if (missingFile != null) {
            Log.e(TAG, "Dados do jogo incompletos, falta: " + missingFile);
            Toast.makeText(this,
                    "Dados do jogo incompletos (falta " + missingFile
                            + "). Baixe os dados do jogo novamente.",
                    Toast.LENGTH_LONG).show();
            super.onCreate(savedInstanceState);
            finish();
            return;
        }

        setFullScreenMode();

        super.onCreate(savedInstanceState);

        // A checagem estava invertida: isSignatureValid() devolve true quando a
        // assinatura confere (e sempre true quando nenhuma assinatura esperada
        // está configurada), então o jogo era bloqueado SEMPRE. Só bloqueia
        // quando a assinatura NÃO é válida.
        if (!SignatureChecker.isSignatureValid(this, getPackageName())) {
            Toast.makeText(this, "Use original launcher! No remake", Toast.LENGTH_LONG).show();
            return;
        }

        mKeyboard = new CustomKeyboard(this);
        mDialog = new DialogManager(this);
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
                    "Não foi possível iniciar o jogo. Veja o arquivo logs.txt.",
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
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            onEventBackPressed();
        }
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
    }
}