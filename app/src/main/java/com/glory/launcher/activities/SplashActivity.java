package com.glory.launcher.activities;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;

import androidx.appcompat.app.AppCompatActivity;

import com.glory.Utils;
import com.glory.game.R;
import com.liulishuo.filedownloader.FileDownloader;

import java.util.List;

import es.dmoral.toasty.Toasty;
import pub.devrel.easypermissions.EasyPermissions;

public class SplashActivity extends AppCompatActivity implements EasyPermissions.PermissionCallbacks {
    // permissions
    private static final int MAIN_PERMISSIONS_REQUEST_CODE = 300;
    private Handler handler;
    // Ciclo4: Android 8-10 (minSdk 26, abaixo do R) nao conhece
    // MANAGE_EXTERNAL_STORAGE como permissao de runtime: pedir ela aqui
    // fazia a concessao nunca completar e a splash ficar parada, com
    // texto quebrado e sem saida ao negar. Pre-R so armazenamento;
    // microfone nao e requisito para abrir/jogar (voz e no Discord).
    String[] main_permissions = {
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            Manifest.permission.READ_EXTERNAL_STORAGE
    };
    private boolean initialized = false;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        handler = new Handler();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                Utils.writeLog(this, 'i', "app sucessfully started!");
                Init();
            } else {
                openAllFilesAccessSettings();
            }
        } else {
            if (EasyPermissions.hasPermissions(this, main_permissions)) {
                Utils.writeLog(this, 'i', "app sucessfully started!");
                Init();
            } else {
                Utils.writeLog(this, 'i', "app not have full permissions!!!");
                EasyPermissions.requestPermissions(this,
                        "O Nexus precisa da permissão de acesso aos arquivos para guardar os dados do jogo no celular.",
                        MAIN_PERMISSIONS_REQUEST_CODE, main_permissions);
            }
        }
    }
    /** v1.17: permissao negada/revogada nao fecha o app em silencio nem
     *  manda baixar: explica em portugues que os dados continuam no
     *  celular e oferece tentar de novo. */
    private void showPermissionNeededDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Seus dados continuam no celular")
                .setMessage("O Nexus precisa da permissão de acesso a todos os arquivos "
                        + "para enxergar os dados do jogo que já estão no celular. "
                        + "Sem ela parece que os dados sumiram, mas não sumiram e "
                        + "não precisa baixar de novo.\n\nAtive \"Permitir acesso a "
                        + "todos os arquivos\" para o Nexus e volte.")
                .setCancelable(false)
                .setPositiveButton("Tentar de novo", (dialog, which) -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        openAllFilesAccessSettings();
                    } else {
                        EasyPermissions.requestPermissions(this,
                                "O Nexus precisa da permissão de acesso aos arquivos para guardar os dados do jogo no celular.",
                                MAIN_PERMISSIONS_REQUEST_CODE, main_permissions);
                    }
                })
                .setNegativeButton("Fechar", (dialog, which) -> finish())
                .show();
    }

    /** Alguns aparelhos nao tem a tela de acesso a todos os arquivos:
     *  sem try/catch a primeira abertura fechava. Cai para a tela de
     *  informacoes do app, onde a permissao tambem pode ser ativada. */
    private void openAllFilesAccessSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.fromParts("package", getPackageName(), null));
            startActivityForResult(intent, MAIN_PERMISSIONS_REQUEST_CODE);
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.fromParts("package", getPackageName(), null));
                startActivityForResult(intent, MAIN_PERMISSIONS_REQUEST_CODE);
            } catch (Exception ignored) {
                showPermissionNeededDialog();
            }
        }
    }

    private void Init()
    {
        if (initialized) return;
        initialized = true;
        FileDownloader.setup(this);
        // B4/B8: sem loadAPI/backend morto e sem FIRST_START (gravada e
        // nunca lida; o guia usa GUIDE_SEEN). Noticias vem do changelog
        // do manifest.json (WhatsNewDialog), servidores sao fixos no App.
        startLauncher();
    }

    private void startLauncher() {
        handler.postDelayed((Runnable) () -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtras(getIntent());
            // v1.22 L4: atalho do icone chega como action; repassa para a
            // tela inicial disparar o mesmo fluxo do botao JOGAR.
            if (getIntent() != null && getIntent().getAction() != null) {
                intent.setAction(getIntent().getAction());
            }
            startActivity(intent);
            finish();
        }, 1000);
    }

    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        EasyPermissions.onRequestPermissionsResult(requestCode, permissions, grantResults, this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MAIN_PERMISSIONS_REQUEST_CODE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Environment.isExternalStorageManager()) {
                    Init();
                } else {
                    showPermissionNeededDialog();
                }
            }
        }
    }

    public void onPermissionsGranted(int requestCode, List<String> list) {
        if(requestCode == MAIN_PERMISSIONS_REQUEST_CODE) {
            Init();
        }
    }
    public void onPermissionsDenied(int requestCode, List<String> list) {
        if (requestCode == MAIN_PERMISSIONS_REQUEST_CODE && !initialized) {
            // Ciclo4: negar nao pode deixar a splash parada sem saida.
            showPermissionNeededDialog();
        }
    }
}