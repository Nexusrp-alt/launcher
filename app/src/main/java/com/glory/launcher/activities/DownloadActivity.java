package com.glory.launcher.activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/**
 * B8: tela legada de download (592 linhas, fluxo antigo da base Glory).
 * Nenhum caminho vivo chegava nela: so fragmentos mortos e um ramo do
 * Utils que dependia do backend removido no B4. Em vez de manter codigo
 * morto que baixa de URL nula, ela agora so redireciona para o fluxo
 * atual (DataDownloadActivity + DataDownloadService, com manifest,
 * Wi-Fi-only e retomada). A classe continua existindo para o
 * AndroidManifest e qualquer Intent antigo nao quebrarem.
 */
public class DownloadActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = new Intent(this, DataDownloadActivity.class);
        if (getIntent() != null && getIntent().getExtras() != null) {
            intent.putExtras(getIntent().getExtras());
        }
        startActivity(intent);
        finish();
    }
}
