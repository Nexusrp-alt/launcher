package com.glory.launcher.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.glory.game.R;
import com.glory.launcher.Preferences;

// L2 (ideia 5): guia "Como jogar" - 3 telas simples com imagem.
// Aparece so na primeira abertura (flag GUIDE_SEEN em Preferences);
// depois some. Para rever, usar o botao "Como jogar" na tela inicial.
// Textos curtos em portugues sem acentos, no padrao do launcher.
// Imagens reaproveitadas de drawables que ja existem no app.
public class GuideActivity extends AppCompatActivity {

    private static final String[] TITLES = {
            "1. Baixe os dados",
            "2. Escolha o servidor",
            "3. Crie seu personagem"
    };

    private static final String[] TEXTS = {
            "Na tela inicial, toque em Baixar dados e espere terminar. O celular precisa de uns 5 GB livres.",
            "Com os dados prontos, toque em Entrar no jogo e escolha o servidor Nexus RP.",
            "Digite seu nome no formato Nome_Sobrenome, crie seu personagem na Praca e bom jogo!"
    };

    private static final int[] IMAGES = {
            R.drawable.ic_data_missing,
            R.drawable.ic_play_arrow,
            R.drawable.logobg
    };

    private int step = 0;
    private ImageView ivImage;
    private TextView tvTitle;
    private TextView tvText;
    private TextView tvDots;
    private Button btnBack;
    private Button btnNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Marca como visto logo na abertura: mesmo que o app seja fechado
        // no meio do guia, ele nao volta a aparecer em loop.
        Preferences.putBoolean(this, Preferences.GUIDE_SEEN, true);
        setContentView(R.layout.activity_guide);

        ivImage = findViewById(R.id.iv_guide_image);
        tvTitle = findViewById(R.id.tv_guide_title);
        tvText = findViewById(R.id.tv_guide_text);
        tvDots = findViewById(R.id.tv_guide_dots);
        btnBack = findViewById(R.id.btn_guide_back);
        btnNext = findViewById(R.id.btn_guide_next);
        TextView btnSkip = findViewById(R.id.btn_guide_skip);

        btnBack.setOnClickListener(v -> {
            if (step > 0) {
                step--;
                updateStep();
            }
        });
        btnNext.setOnClickListener(v -> {
            if (step < TITLES.length - 1) {
                step++;
                updateStep();
            } else {
                finish();
            }
        });
        if (btnSkip != null) {
            btnSkip.setOnClickListener(v -> finish());
        }
        updateStep();
    }

    private void updateStep() {
        ivImage.setImageResource(IMAGES[step]);
        tvTitle.setText(TITLES[step]);
        tvText.setText(TEXTS[step]);
        tvDots.setText((step + 1) + " de " + TITLES.length);
        btnBack.setVisibility(step == 0 ? View.GONE : View.VISIBLE);
        btnNext.setText(step == TITLES.length - 1 ? "Comecar a jogar" : "Proximo");
    }
}
