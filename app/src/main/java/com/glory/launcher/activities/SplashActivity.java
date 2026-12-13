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
    String[] main_permissions = {
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.MANAGE_EXTERNAL_STORAGE,
            Manifest.permission.RECORD_AUDIO
    };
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
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                Uri uri = Uri.fromParts("package", getPackageName(), null);
                intent.setData(uri);
                startActivityForResult(intent, MAIN_PERMISSIONS_REQUEST_CODE);
            }
        } else {
            if (EasyPermissions.hasPermissions(this, main_permissions)) {
                Utils.writeLog(this, 'i', "app sucessfully started!");
                Init();
            } else {
                Utils.writeLog(this, 'i', "app not have full permissions!!!");
                EasyPermissions.requestPermissions(this,
                        "Ð¿Ñ€Ð¸Ð»Ð¾Ð¶ÐµÐ½Ð¸ÑŽ Ñ‚Ñ€ÐµÐ±ÑƒÐµÑ‚ÑÑ Ñ€Ð°Ð·Ñ€ÐµÑˆÐµÐ½Ð¸Ðµ Ð½Ð° Ð·Ð°Ð¿Ð¸ÑÑŒ Ð² Ð¿Ð°Ð¼ÑÑ‚ÑŒ",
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
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.fromParts("package", getPackageName(), null));
                    startActivityForResult(intent, MAIN_PERMISSIONS_REQUEST_CODE);
                })
                .setNegativeButton("Fechar", (dialog, which) -> finish())
                .show();
    }

    private void Init()
    {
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
        if(requestCode == MAIN_PERMISSIONS_REQUEST_CODE) {
            Utils.writeLog(SplashActivity.this, 'i', "Ð¾ÑˆÐ¸Ð±ÐºÐ° Ð²Ñ‹Ð´Ð°Ñ‡Ð¸ Ñ€Ð°Ð·Ñ€ÐµÑˆÐµÐ½Ð¸Ð¹");
            //finish();
        }
    }
}