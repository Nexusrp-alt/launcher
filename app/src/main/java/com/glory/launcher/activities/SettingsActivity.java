package com.glory.launcher.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.glory.launcher.Preferences;
import com.glory.launcher.util.DiscordHelper;
import com.glory.launcher.util.LauncherExtras;
import com.glory.game.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {

    private ImageView btnBack;
    private LinearLayout cardHudNexus, cardHudClassic;
    private RadioButton radioHudNexus, radioHudClassic;

    private Button btnFps30, btnFps60, btnFps90, btnFps120;
    private SwitchCompat switchFpsCounter, switchFastConnect, switchWifiOnly;
    private Button btnVoiceDiscord;
    // v1.22: L1 modo bateria, L3 limpar espaco, L5 backup
    private SwitchCompat switchBatterySaver;
    private TextView tvBatteryStatus;
    private Button btnCleanCache, btnExportSettings, btnImportSettings;
    private static final int REQ_EXPORT_BACKUP = 2201;
    private static final int REQ_IMPORT_BACKUP = 2202;

    private SeekBar seekbarChatFont, seekbarChatWidth, seekbarChatLines;
    private TextView tvChatFontLabel, tvChatWidthLabel, tvChatLinesLabel;
    // v1.21: tamanho/transparencia dos botoes do jogo
    private SeekBar seekbarButtonSize, seekbarButtonOpacity;
    private TextView tvButtonSizeLabel, tvButtonOpacityLabel;

    private Button btnSave, btnReset;

    private String selectedHud = "nexus";
    private int selectedFps = 60;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        initViews();
        loadSettings();
        setupListeners();
    }

    private void initViews() {
        btnBack = findViewById(R.id.btn_settings_back);

        cardHudNexus = findViewById(R.id.card_hud_nexus);
        cardHudClassic = findViewById(R.id.card_hud_classic);
        radioHudNexus = findViewById(R.id.radio_hud_nexus);
        radioHudClassic = findViewById(R.id.radio_hud_classic);

        btnFps30 = findViewById(R.id.btn_fps_30);
        btnFps60 = findViewById(R.id.btn_fps_60);
        btnFps90 = findViewById(R.id.btn_fps_90);
        btnFps120 = findViewById(R.id.btn_fps_120);

        switchFpsCounter = findViewById(R.id.switch_fps_counter);
        switchFastConnect = findViewById(R.id.switch_fast_connect);
        switchWifiOnly = findViewById(R.id.switch_wifi_only);
        btnVoiceDiscord = findViewById(R.id.btn_voice_discord);

        seekbarChatFont = findViewById(R.id.seekbar_chat_font);
        seekbarChatWidth = findViewById(R.id.seekbar_chat_width);
        seekbarChatLines = findViewById(R.id.seekbar_chat_lines);

        tvChatFontLabel = findViewById(R.id.tv_chat_font_label);
        tvChatWidthLabel = findViewById(R.id.tv_chat_width_label);
        tvChatLinesLabel = findViewById(R.id.tv_chat_lines_label);

        seekbarButtonSize = findViewById(R.id.seekbar_button_size);
        seekbarButtonOpacity = findViewById(R.id.seekbar_button_opacity);
        tvButtonSizeLabel = findViewById(R.id.tv_button_size_label);
        tvButtonOpacityLabel = findViewById(R.id.tv_button_opacity_label);

        switchBatterySaver = findViewById(R.id.switch_battery_saver);
        tvBatteryStatus = findViewById(R.id.tv_battery_status);
        btnCleanCache = findViewById(R.id.btn_clean_cache);
        btnExportSettings = findViewById(R.id.btn_export_settings);
        btnImportSettings = findViewById(R.id.btn_import_settings);

        btnSave = findViewById(R.id.btn_save_settings);
        btnReset = findViewById(R.id.btn_reset_settings);
    }

    private void loadSettings() {
        // 1. HUD Type
        selectedHud = Preferences.getString(this, Preferences.HUD_TYPE, "nexus");
        // Migração: qualquer valor antigo/desconhecido salvo no celular passa a valer como "nexus"
        if (!"nexus".equalsIgnoreCase(selectedHud) && !"classic".equalsIgnoreCase(selectedHud)) {
            selectedHud = "nexus";
        }
        updateHudSelectionUI("classic".equalsIgnoreCase(selectedHud));

        // 2. FPS Limit
        String fpsStr = Preferences.getString(this, Preferences.FPS_LIMIT, "60");
        try {
            selectedFps = Integer.parseInt(fpsStr);
        } catch (Exception e) {
            selectedFps = 60;
        }
        updateFpsUI(selectedFps);

        // 3. FPS Counter & Fast Connect
        boolean fpsCounter = Preferences.getBoolean(this, Preferences.FPS_COUNTER, false);
        switchFpsCounter.setChecked(fpsCounter);

        boolean fastConnect = Preferences.getBoolean(this, Preferences.FAST_CONNECT, true);
        switchFastConnect.setChecked(fastConnect);

        // B6: baixar so no Wi-Fi, ligado por padrao
        boolean wifiOnly = Preferences.getBoolean(this, Preferences.WIFI_ONLY_DOWNLOAD, true);
        if (switchWifiOnly != null) switchWifiOnly.setChecked(wifiOnly);

        // v1.22 L1: modo bateria (desligado por padrao) + estado na tela
        boolean batterySaver = Preferences.getBoolean(this, Preferences.BATTERY_SAVER_MODE, false);
        if (switchBatterySaver != null) switchBatterySaver.setChecked(batterySaver);
        updateBatteryStatus();

        // 4. Chat settings
        int chatFont = 20;
        try {
            String fontStr = Preferences.getString(this, Preferences.CHAT_FONT_SIZE, "20");
            chatFont = Math.round(Float.parseFloat(fontStr));
        } catch (Exception ignored) {}
        if (chatFont < 14) chatFont = 14;
        if (chatFont > 36) chatFont = 36;
        seekbarChatFont.setProgress(chatFont - 14);
        tvChatFontLabel.setText(String.format(Locale.getDefault(), "Tamanho da fonte do chat: %dpt", chatFont));

        int chatWidth = 45;
        try {
            String widthStr = Preferences.getString(this, Preferences.CHAT_WIDTH_PERCENT, "45");
            chatWidth = Math.round(Float.parseFloat(widthStr));
        } catch (Exception ignored) {}
        if (chatWidth < 30) chatWidth = 30;
        if (chatWidth > 70) chatWidth = 70;
        seekbarChatWidth.setProgress(chatWidth - 30);
        tvChatWidthLabel.setText(String.format(Locale.getDefault(), "Largura da caixa do chat: %d%%", chatWidth));

        int chatLines = 7;
        try {
            String linesStr = Preferences.getString(this, Preferences.CHAT_LINES_COUNT, "7");
            chatLines = Integer.parseInt(linesStr);
        } catch (Exception ignored) {}
        if (chatLines < 4) chatLines = 4;
        if (chatLines > 15) chatLines = 15;
        seekbarChatLines.setProgress(chatLines - 4);
        tvChatLinesLabel.setText(String.format(Locale.getDefault(), "Quantidade de linhas do chat: %d linhas", chatLines));

        // 5. Botoes do jogo (v1.21): tamanho 70-130%, opacidade 30-100%
        int buttonSize = Preferences.getInt(this, Preferences.BUTTON_SIZE_PERCENT, 100);
        if (buttonSize < 70) buttonSize = 70;
        if (buttonSize > 130) buttonSize = 130;
        if (seekbarButtonSize != null) seekbarButtonSize.setProgress(buttonSize - 70);
        if (tvButtonSizeLabel != null) {
            tvButtonSizeLabel.setText(String.format(Locale.getDefault(),
                    "Tamanho dos botões: %d%%", buttonSize));
        }
        int buttonOpacity = Preferences.getInt(this, Preferences.BUTTON_OPACITY_PERCENT, 100);
        if (buttonOpacity < 30) buttonOpacity = 30;
        if (buttonOpacity > 100) buttonOpacity = 100;
        if (seekbarButtonOpacity != null) seekbarButtonOpacity.setProgress(buttonOpacity - 30);
        if (tvButtonOpacityLabel != null) {
            tvButtonOpacityLabel.setText(String.format(Locale.getDefault(),
                    "Transparência dos botões: %d%%%s", buttonOpacity,
                    buttonOpacity >= 100 ? " (sólido)" : ""));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        persistSettings(false);
    }

    private void setupListeners() {
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                persistSettings(false);
                finish();
            });
        }

        // HUD Selection
        if (cardHudNexus != null) {
            cardHudNexus.setOnClickListener(v -> {
                selectedHud = "nexus";
                updateHudSelectionUI(false);
                persistSettings(false);
            });
        }
        if (cardHudClassic != null) {
            cardHudClassic.setOnClickListener(v -> {
                selectedHud = "classic";
                updateHudSelectionUI(true);
                persistSettings(false);
            });
        }

        // FPS Limit Buttons
        btnFps30.setOnClickListener(v -> { selectedFps = 30; updateFpsUI(30); });
        btnFps60.setOnClickListener(v -> { selectedFps = 60; updateFpsUI(60); });
        btnFps90.setOnClickListener(v -> { selectedFps = 90; updateFpsUI(90); });
        btnFps120.setOnClickListener(v -> { selectedFps = 120; updateFpsUI(120); });

        // SeekBars
        seekbarChatFont.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int font = 14 + progress;
                tvChatFontLabel.setText(String.format(Locale.getDefault(), "Tamanho da fonte do chat: %dpt", font));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekbarChatWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int width = 30 + progress;
                tvChatWidthLabel.setText(String.format(Locale.getDefault(), "Largura da caixa do chat: %d%%", width));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        seekbarChatLines.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int lines = 4 + progress;
                tvChatLinesLabel.setText(String.format(Locale.getDefault(), "Quantidade de linhas do chat: %d linhas", lines));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // v1.21: sliders dos botoes do jogo (rotulo ao vivo; salva no
        // Salvar/voltar/onPause, igual aos sliders do chat)
        if (seekbarButtonSize != null) {
            seekbarButtonSize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (tvButtonSizeLabel != null) {
                        tvButtonSizeLabel.setText(String.format(Locale.getDefault(),
                                "Tamanho dos botões: %d%%", 70 + progress));
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }
        if (seekbarButtonOpacity != null) {
            seekbarButtonOpacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int opacity = 30 + progress;
                    if (tvButtonOpacityLabel != null) {
                        tvButtonOpacityLabel.setText(String.format(Locale.getDefault(),
                                "Transparência dos botões: %d%%%s", opacity,
                                opacity >= 100 ? " (sólido)" : ""));
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }

        // B3: voz e no Discord (dentro do jogo nao existe sem plugin)
        if (btnVoiceDiscord != null) {
            btnVoiceDiscord.setOnClickListener(v -> DiscordHelper.openVoiceChannel(this));
        }

        // v1.22 L1: ligar/desligar o modo bateria ja aplica o teto
        if (switchBatterySaver != null) {
            switchBatterySaver.setOnCheckedChangeListener((buttonView, isChecked) -> {
                Preferences.putBoolean(this, Preferences.BATTERY_SAVER_MODE, isChecked);
                LauncherExtras.applyFpsCap(this);
                updateBatteryStatus();
            });
        }
        // v1.22 L3: limpar espaco com confirmacao
        if (btnCleanCache != null) {
            btnCleanCache.setOnClickListener(v -> confirmCleanCache());
        }
        // v1.22 L5: backup das configuracoes via seletor de arquivos
        if (btnExportSettings != null) {
            btnExportSettings.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, "nexus-backup-configuracoes.json");
                try {
                    startActivityForResult(intent, REQ_EXPORT_BACKUP);
                } catch (Exception e) {
                    Toast.makeText(this, "Não foi possível abrir o seletor de arquivos", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnImportSettings != null) {
            btnImportSettings.setOnClickListener(v -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(intent, REQ_IMPORT_BACKUP);
                } catch (Exception e) {
                    Toast.makeText(this, "Não foi possível abrir o seletor de arquivos", Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Save Button
        btnSave.setOnClickListener(v -> saveSettings());

        // Reset Button
        btnReset.setOnClickListener(v -> resetToDefaults());
    }

    private void updateHudSelectionUI(boolean isClassic) {
        if (isClassic) {
            cardHudClassic.setBackgroundResource(R.drawable.settings_card_selected_bg);
            radioHudClassic.setChecked(true);
            cardHudNexus.setBackgroundResource(R.drawable.settings_card_bg);
            radioHudNexus.setChecked(false);
        } else {
            cardHudNexus.setBackgroundResource(R.drawable.settings_card_selected_bg);
            radioHudNexus.setChecked(true);
            cardHudClassic.setBackgroundResource(R.drawable.settings_card_bg);
            radioHudClassic.setChecked(false);
        }
    }

    private void updateFpsUI(int fps) {
        btnFps30.setBackgroundResource(fps == 30 ? R.drawable.settings_pill_selected_bg : R.drawable.settings_pill_bg);
        btnFps30.setTextColor(fps == 30 ? 0xFF101014 : 0xFFFFFFFF);

        btnFps60.setBackgroundResource(fps == 60 ? R.drawable.settings_pill_selected_bg : R.drawable.settings_pill_bg);
        btnFps60.setTextColor(fps == 60 ? 0xFF101014 : 0xFFFFFFFF);

        btnFps90.setBackgroundResource(fps == 90 ? R.drawable.settings_pill_selected_bg : R.drawable.settings_pill_bg);
        btnFps90.setTextColor(fps == 90 ? 0xFF101014 : 0xFFFFFFFF);

        btnFps120.setBackgroundResource(fps == 120 ? R.drawable.settings_pill_selected_bg : R.drawable.settings_pill_bg);
        btnFps120.setTextColor(fps == 120 ? 0xFF101014 : 0xFFFFFFFF);
    }

    private void persistSettings(boolean showToast) {
        // Save to Preferences
        Preferences.putString(this, Preferences.HUD_TYPE, selectedHud);
        Preferences.putString(this, Preferences.FPS_LIMIT, String.valueOf(selectedFps));
        if (switchFpsCounter != null) Preferences.putBoolean(this, Preferences.FPS_COUNTER, switchFpsCounter.isChecked());
        if (switchFastConnect != null) Preferences.putBoolean(this, Preferences.FAST_CONNECT, switchFastConnect.isChecked());
        if (switchWifiOnly != null) Preferences.putBoolean(this, Preferences.WIFI_ONLY_DOWNLOAD, switchWifiOnly.isChecked());
        if (switchBatterySaver != null) Preferences.putBoolean(this, Preferences.BATTERY_SAVER_MODE, switchBatterySaver.isChecked());

        int chatFont = (seekbarChatFont != null) ? (14 + seekbarChatFont.getProgress()) : 20;
        int chatWidth = (seekbarChatWidth != null) ? (30 + seekbarChatWidth.getProgress()) : 45;
        int chatLines = (seekbarChatLines != null) ? (4 + seekbarChatLines.getProgress()) : 7;

        Preferences.putString(this, Preferences.CHAT_FONT_SIZE, String.valueOf(chatFont));
        Preferences.putString(this, Preferences.CHAT_WIDTH_PERCENT, String.valueOf(chatWidth));
        Preferences.putString(this, Preferences.CHAT_LINES_COUNT, String.valueOf(chatLines));

        // v1.21: botoes do jogo salvos no aparelho (SharedPreferences)
        int buttonSize = (seekbarButtonSize != null) ? (70 + seekbarButtonSize.getProgress()) : 100;
        int buttonOpacity = (seekbarButtonOpacity != null) ? (30 + seekbarButtonOpacity.getProgress()) : 100;
        Preferences.putInt(this, Preferences.BUTTON_SIZE_PERCENT, buttonSize);
        Preferences.putInt(this, Preferences.BUTTON_OPACITY_PERCENT, buttonOpacity);

        // Sync to settings.ini if available
        syncToSettingsIni(selectedFps, switchFpsCounter != null && switchFpsCounter.isChecked(), chatLines, chatFont, chatWidth, buttonSize, buttonOpacity);

        // v1.22 L1: depois de sincronizar, o teto do modo bateria
        // (se ligado) sobrescreve so a linha FPSLimit do ini.
        LauncherExtras.applyFpsCap(this);
        updateBatteryStatus();

        if (showToast) {
            Toast.makeText(this, "Configurações salvas com sucesso", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveSettings() {
        persistSettings(true);
        finish();
    }

    private void resetToDefaults() {
        selectedHud = "nexus";
        updateHudSelectionUI(false);

        selectedFps = 60;
        updateFpsUI(60);

        if (switchFpsCounter != null) switchFpsCounter.setChecked(false);
        if (switchFastConnect != null) switchFastConnect.setChecked(true);
        if (switchWifiOnly != null) switchWifiOnly.setChecked(true);
        if (switchBatterySaver != null) switchBatterySaver.setChecked(false);

        if (seekbarChatFont != null) seekbarChatFont.setProgress(6); // 20
        if (seekbarChatWidth != null) seekbarChatWidth.setProgress(15); // 45
        if (seekbarChatLines != null) seekbarChatLines.setProgress(3); // 7

        tvChatFontLabel.setText("Tamanho da fonte do chat: 20pt");
        tvChatWidthLabel.setText("Largura da caixa do chat: 45%");
        tvChatLinesLabel.setText("Quantidade de linhas do chat: 7 linhas");

        // v1.21: voltar ao padrao tambem nos botoes do jogo
        if (seekbarButtonSize != null) seekbarButtonSize.setProgress(30); // 100%
        if (seekbarButtonOpacity != null) seekbarButtonOpacity.setProgress(70); // 100%
        if (tvButtonSizeLabel != null) tvButtonSizeLabel.setText("Tamanho dos botões: 100%");
        if (tvButtonOpacityLabel != null) tvButtonOpacityLabel.setText("Transparência dos botões: 100% (sólido)");

        persistSettings(false);
        Toast.makeText(this, "Configurações restauradas para o padrão", Toast.LENGTH_SHORT).show();
    }

    // v1.22 L1: estado do modo bateria na tela de configuracoes
    private void updateBatteryStatus() {
        if (tvBatteryStatus != null) {
            tvBatteryStatus.setText(LauncherExtras.batteryStatusText(this));
        }
    }

    // v1.22 L3: limpar espaco (so cache/temporarios do launcher)
    private void confirmCleanCache() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Limpar espaço?")
                .setMessage("Apaga só os arquivos temporários do Nexus (fotos da tela compartilhadas e restos de download parado).\n\n"
                        + "Não apaga os dados do jogo, sua conta nem suas configurações.\n\n"
                        + "Se um download dos dados estava interrompido, ele recomeça do zero.")
                .setPositiveButton("Limpar", (dialog, which) -> {
                    new Thread(() -> {
                        long freed = LauncherExtras.cleanLauncherCache(this);
                        runOnUiThread(() -> Toast.makeText(this,
                                freed > 0
                                        ? "Espaço liberado: " + LauncherExtras.formatBytes(freed)
                                        : "Nada para limpar: já estava tudo limpo",
                                Toast.LENGTH_LONG).show());
                    }).start();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // v1.22 L5: resultado do seletor de arquivos do backup
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            new Thread(() -> {
                try {
                    LauncherExtras.writeBackupToUri(this, uri);
                    runOnUiThread(() -> Toast.makeText(this,
                            "Cópia das configurações salva", Toast.LENGTH_SHORT).show());
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Não consegui salvar a cópia", Toast.LENGTH_SHORT).show());
                }
            }).start();
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            new Thread(() -> {
                try {
                    int applied = LauncherExtras.importSettingsBackup(this, uri);
                    runOnUiThread(() -> {
                        loadSettings();
                        persistSettings(false);
                        Toast.makeText(this,
                                "Cópia recuperada: " + applied + " configurações aplicadas",
                                Toast.LENGTH_LONG).show();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Esse arquivo não é uma cópia válida do Nexus",
                            Toast.LENGTH_LONG).show());
                }
            }).start();
        }
    }

    private void syncToSettingsIni(int fpsLimit, boolean fpsCounter, int chatLines, int chatFontSize, int chatWidth, int buttonSize, int buttonOpacity) {
        try {
            // v1.21: o nativo le <pasta do jogo>/SAMP/settings.ini
            // (Config.GAME_PATH). Antes a sincronizacao so procurava na
            // pasta do app e num caminho antigo: com os dados em
            // NexusMobile, os sliders nunca chegavam ao jogo.
            File iniFile = new File(com.glory.Config.GAME_PATH + "SAMP/settings.ini");
            if (!iniFile.exists()) iniFile = null;
            File externalDir = getExternalFilesDir(null);
            if (iniFile == null && externalDir != null) {
                iniFile = new File(externalDir, "SAMP/settings.ini");
            }
            if (iniFile == null || !iniFile.exists()) {
                File altFile = new File(Environment.getExternalStorageDirectory(), "Android/data/com.glory.game/files/SAMP/settings.ini");
                if (altFile.exists()) {
                    iniFile = altFile;
                }
            }

            if (iniFile != null && iniFile.exists()) {
                List<String> lines = new ArrayList<>();
                boolean foundHudType = false;
                boolean foundFpsLimit = false, foundFps = false, foundChatLines = false;
                boolean foundFontSize = false, foundChatSizeX = false;
                boolean foundButtonScale = false, foundButtonOpacity = false;
                // v1.21: % do slider vira fracao que o nativo espera
                String buttonScale = String.format(Locale.US, "%.6f", buttonSize / 100.0f);
                String buttonOpacityStr = String.format(Locale.US, "%.6f", buttonOpacity / 100.0f);
                boolean isClassic = "classic".equalsIgnoreCase(selectedHud);
                // B2: largura do slider (%) vira fracao 0.30-0.70, que e o
                // que o nativo espera em ChatSizeX (uisettings normaliza).
                String chatSizeX = String.format(Locale.US, "%.6f", chatWidth / 100.0f);
                try (BufferedReader reader = new BufferedReader(new FileReader(iniFile))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.startsWith("FPSLimit=")) {
                            lines.add("FPSLimit=" + fpsLimit);
                            foundFpsLimit = true;
                        } else if (trimmed.startsWith("fps=")) {
                            lines.add("fps=" + (fpsCounter ? "1" : "0"));
                            foundFps = true;
                        } else if (trimmed.startsWith("chatlines=")) {
                            lines.add("chatlines=" + chatLines);
                            foundChatLines = true;
                        } else if (trimmed.startsWith("FontSize=")) {
                            // B2: antes o slider de fonte nunca chegava ao ini
                            lines.add("FontSize=" + chatFontSize + ".000000");
                            foundFontSize = true;
                        } else if (trimmed.startsWith("ChatSizeX=")) {
                            // B2: antes so o HUD classico forcava 1150 fixo;
                            // agora vale o slider nos dois HUDs
                            lines.add("ChatSizeX=" + chatSizeX);
                            foundChatSizeX = true;
                        } else if (trimmed.startsWith("buttonscale=")) {
                            lines.add("buttonscale=" + buttonScale);
                            foundButtonScale = true;
                        } else if (trimmed.startsWith("buttonopacity=")) {
                            lines.add("buttonopacity=" + buttonOpacityStr);
                            foundButtonOpacity = true;
                        } else if (trimmed.startsWith("hud_type=")) {
                            lines.add("hud_type=" + selectedHud);
                            foundHudType = true;
                        } else if (trimmed.startsWith("ChatPosX=") && isClassic) {
                            lines.add("ChatPosX=325.000000");
                        } else if (trimmed.startsWith("ChatPosY=") && isClassic) {
                            lines.add("ChatPosY=25.000000");
                        } else {
                            lines.add(line);
                        }
                    }
                }

                // B2: ini antigo pode nao ter as chaves — insere as que
                // faltam logo depois do cabecalho [gui] (o nativo le da
                // secao gui; no fim do arquivo cairia em outra secao).
                List<String> missing = new ArrayList<>();
                if (!foundHudType) missing.add("hud_type=" + selectedHud);
                if (!foundFpsLimit) missing.add("FPSLimit=" + fpsLimit);
                if (!foundFps) missing.add("fps=" + (fpsCounter ? "1" : "0"));
                if (!foundChatLines) missing.add("chatlines=" + chatLines);
                if (!foundFontSize) missing.add("FontSize=" + chatFontSize + ".000000");
                if (!foundChatSizeX) missing.add("ChatSizeX=" + chatSizeX);
                if (!foundButtonScale) missing.add("buttonscale=" + buttonScale);
                if (!foundButtonOpacity) missing.add("buttonopacity=" + buttonOpacityStr);
                if (!missing.isEmpty()) {
                    int guiIndex = -1;
                    for (int i = 0; i < lines.size(); i++) {
                        if (lines.get(i).trim().equalsIgnoreCase("[gui]")) { guiIndex = i; break; }
                    }
                    if (guiIndex >= 0) {
                        lines.addAll(guiIndex + 1, missing);
                    } else {
                        lines.add("[gui]");
                        lines.addAll(missing);
                    }
                }

                // v1.28 ciclo2: escrita atomica -- truncar o ini e
                // morrer no meio corrompia o settings.ini inteiro
                // (nick/senha/ajustes). Temporario + rename.
                File tmpIni = new File(iniFile.getParentFile(),
                        iniFile.getName() + ".nexus_tmp");
                try (FileWriter writer = new FileWriter(tmpIni, false)) {
                    for (String l : lines) {
                        writer.write(l + "\n");
                    }
                }
                if (!tmpIni.renameTo(iniFile)) {
                    tmpIni.delete();
                }
            }
        } catch (Exception ignored) {}
    }
}
