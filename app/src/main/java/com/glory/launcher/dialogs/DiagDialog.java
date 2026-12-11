package com.glory.launcher.dialogs;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

public class DiagDialog extends Dialog {

    private static final String[] BISECT_SWITCHES = {
            "nohook_pipelines",
            "no_weapon_hooks",
            "no_radar_sync",
            "no_chat_touch",
            "no_chat",
            "no_money_sync",
            "no_weapon_hud",
            "no_perf_logger"
    };

    private static final String[] BISECT_DESCS = {
            "nohook_pipelines (desativar hook do pipeline de gráficos)",
            "no_weapon_hooks (desativar hooks de tiro e armas)",
            "no_radar_sync (desativar sincronização do radar)",
            "no_chat_touch (desativar detecção de toque no chat)",
            "no_chat (não renderizar o chat dentro do jogo)",
            "no_money_sync (desativar sincronização de dinheiro)",
            "no_weapon_hud (desativar JNI do ícone e da bala da arma no HUD)",
            "no_perf_logger (desativar registro de desempenho PERF)"
    };

    private TextView logTextView;

    public static String getGameDirectory() {
        File f1 = new File("/storage/emulated/0/NexusMobile/");
        if (f1.exists()) return f1.getAbsolutePath();
        File f2 = new File("/sdcard/NexusMobile/");
        if (f2.exists()) return f2.getAbsolutePath();
        return "/storage/emulated/0/NexusMobile/";
    }

    public DiagDialog(@NonNull Context context) {
        super(context);
    }

    public static void show(Context context) {
        DiagDialog dialog = new DiagDialog(context);
        dialog.show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (getWindow() != null) {
            getWindow().setBackgroundDrawable(new ColorDrawable(0xEE12101A));
            getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        ScrollView scrollView = new ScrollView(getContext());
        scrollView.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        // Header Title
        TextView title = new TextView(getContext());
        title.setText("Painel de diagnóstico (Diagnostics & Crash Analyzer)");
        title.setTextColor(Color.parseColor("#DAA520"));
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 24);
        root.addView(title);

        // Section: Symbols Info
        TextView symTitle = new TextView(getContext());
        symTitle.setText("Informações de símbolos e versão (Symbols & Build Info):");
        symTitle.setTextColor(Color.WHITE);
        symTitle.setTextSize(14);
        symTitle.setPadding(0, 8, 0, 8);
        root.addView(symTitle);

        TextView symInfo = new TextView(getContext());
        String infoText = "Version Code: 1 (Nexus)\n" +
                "Architectures: arm64-v8a, armeabi-v7a\n" +
                "Symbols Directory: symbols/release/\n" +
                "Data Dir: " + getGameDirectory();
        symInfo.setText(infoText);
        symInfo.setTextColor(Color.parseColor("#CCCCCC"));
        symInfo.setTextSize(12);
        symInfo.setPadding(16, 12, 16, 12);
        symInfo.setBackgroundColor(0x33FFFFFF);
        root.addView(symInfo);

        Button copySymBtn = new Button(getContext());
        copySymBtn.setText("Copiar dados da build e dos símbolos");
        copySymBtn.setTextColor(Color.BLACK);
        copySymBtn.setBackgroundColor(Color.parseColor("#DAA520"));
        copySymBtn.setOnClickListener(v -> {
            copyToClipboard("Nexus Build & Symbols", infoText);
            Toast.makeText(getContext(), "Informações de símbolos copiadas", Toast.LENGTH_SHORT).show();
        });
        root.addView(copySymBtn);

        // Section: Bisect Switches
        TextView bisectTitle = new TextView(getContext());
        bisectTitle.setText("\nChaves de teste bisect (Bisect Switches):");
        bisectTitle.setTextColor(Color.WHITE);
        bisectTitle.setTextSize(14);
        bisectTitle.setPadding(0, 16, 0, 8);
        root.addView(bisectTitle);

        File gameDir = new File(getGameDirectory());
        for (int i = 0; i < BISECT_SWITCHES.length; i++) {
            final String flagName = BISECT_SWITCHES[i];
            String flagDesc = BISECT_DESCS[i];
            final File flagFile = new File(gameDir, flagName);

            CheckBox cb = new CheckBox(getContext());
            cb.setText(flagDesc);
            cb.setTextColor(Color.parseColor("#EEEEEE"));
            cb.setTextSize(12);
            cb.setChecked(flagFile.exists());
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                try {
                    if (isChecked) {
                        flagFile.createNewFile();
                        Toast.makeText(getContext(), "Ativado: " + flagName, Toast.LENGTH_SHORT).show();
                    } else {
                        if (flagFile.exists()) flagFile.delete();
                        Toast.makeText(getContext(), "Desativado: " + flagName, Toast.LENGTH_SHORT).show();
                    }
                } catch (IOException e) {
                    Toast.makeText(getContext(), "Erro ao alterar o arquivo de flag: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
            root.addView(cb);
        }

        // Section: Diag Log
        TextView logSectionTitle = new TextView(getContext());
        logSectionTitle.setText("\nConteúdo do diag_log.txt:");
        logSectionTitle.setTextColor(Color.WHITE);
        logSectionTitle.setTextSize(14);
        logSectionTitle.setPadding(0, 16, 0, 8);
        root.addView(logSectionTitle);

        logTextView = new TextView(getContext());
        logTextView.setTextColor(Color.parseColor("#00FF66"));
        logTextView.setTextSize(11);
        logTextView.setPadding(16, 16, 16, 16);
        logTextView.setBackgroundColor(0xFF0A0910);
        root.addView(logTextView);

        loadDiagLog();

        LinearLayout btnRow = new LinearLayout(getContext());
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, 16, 0, 16);

        Button copyLogBtn = new Button(getContext());
        copyLogBtn.setText("Copiar log");
        copyLogBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        copyLogBtn.setOnClickListener(v -> {
            copyToClipboard("diag_log.txt", logTextView.getText().toString());
            Toast.makeText(getContext(), "Log copiado para a área de transferência", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(copyLogBtn);

        Button refreshBtn = new Button(getContext());
        refreshBtn.setText("Atualizar");
        refreshBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        refreshBtn.setOnClickListener(v -> {
            loadDiagLog();
            Toast.makeText(getContext(), "Log atualizado", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(refreshBtn);

        Button clearBtn = new Button(getContext());
        clearBtn.setText("Limpar log");
        clearBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clearBtn.setOnClickListener(v -> {
            File logFile = new File(getGameDirectory(), "diag_log.txt");
            if (logFile.exists()) {
                try (FileWriter fw = new FileWriter(logFile, false)) {
                    fw.write("");
                } catch (IOException ignored) {}
            }
            loadDiagLog();
            Toast.makeText(getContext(), "Log apagado", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(clearBtn);

        Button sendBtn = new Button(getContext());
        sendBtn.setText("Enviar erro");
        sendBtn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sendBtn.setOnClickListener(v -> sendDiagLog());
        btnRow.addView(sendBtn);

        root.addView(btnRow);

        Button closeBtn = new Button(getContext());
        closeBtn.setText("Fechar painel");
        closeBtn.setBackgroundColor(Color.parseColor("#444444"));
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setOnClickListener(v -> dismiss());
        root.addView(closeBtn);

        scrollView.addView(root);
        setContentView(scrollView);
    }

    private void loadDiagLog() {
        File logFile = new File(getGameDirectory(), "diag_log.txt");
        if (!logFile.exists()) {
            logTextView.setText("O arquivo diag_log.txt ainda não foi criado.\nCaminho: " + logFile.getAbsolutePath());
            return;
        }

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(logFile))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            if (sb.length() == 0) {
                logTextView.setText("O arquivo de log está vazio.");
            } else {
                logTextView.setText(sb.toString());
            }
        } catch (Exception e) {
            logTextView.setText("Erro ao ler o arquivo de log: " + e.getMessage());
        }
    }

    private void copyToClipboard(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText(label, text);
            clipboard.setPrimaryClip(clip);
        }
    }

    // L2 (ideia 4): envia o diag_log.txt por Intent de compartilhamento
    // (WhatsApp, Discord, e-mail...). O arquivo fica em
    // /storage/emulated/0/NexusMobile/diag_log.txt e ja esta coberto
    // pelo FileProvider (@xml/file_paths tem <external-path path=".">).
    private void sendDiagLog() {
        File logFile = new File(getGameDirectory(), "diag_log.txt");
        if (!logFile.exists() || logFile.length() == 0) {
            Toast.makeText(getContext(), "Ainda nao ha log para enviar", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri fileUri = FileProvider.getUriForFile(
                    getContext(),
                    getContext().getPackageName() + ".fileprovider",
                    logFile);
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_STREAM, fileUri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Nexus RP - diag_log.txt");
            shareIntent.putExtra(Intent.EXTRA_TEXT, "Log de erro do Nexus RP (diag_log.txt). Descreva o que aconteceu:");
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(shareIntent, "Enviar erro pelo:");
            getContext().startActivity(chooser);
        } catch (Exception e) {
            Toast.makeText(getContext(), "Nao foi possivel enviar o log", Toast.LENGTH_SHORT).show();
        }
    }
}
