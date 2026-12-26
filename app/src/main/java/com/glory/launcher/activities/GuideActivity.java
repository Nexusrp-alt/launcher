package com.glory.launcher.activities;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.glory.game.R;
import com.glory.launcher.Preferences;

// L2 (ideia 5): guia "Como jogar" - 5 telas simples com imagem.
// Aparece so na primeira abertura (flag GUIDE_SEEN em Preferences);
// depois some. Para rever, usar o botao "Como jogar" na tela inicial.
// Textos curtos em portugues simples, com acentos.
// Imagens reaproveitadas de drawables que ja existem no app.
public class GuideActivity extends AppCompatActivity {

    private static final String[] TITLES = {
            "1. Antes de começar",
            "2. Baixe os dados do jogo",
            "3. Escolha seu nome",
            "4. Toque em JOGAR",
            "5. Dentro do jogo"
    };

    private static final String[] TEXTS = {
            "Conecte no Wi-Fi e deixe uns 5 GB livres no celular. Assim o download não gasta os dados do seu chip.",
            "Na tela inicial, toque em Baixar dados do jogo (1,7 GB) e espere terminar. Se pausar, continua de onde parou, sem baixar de novo.",
            "Toque no seu nome no topo da tela e digite no formato Nome_Sobrenome, sem espaço nem acento. É esse nome que vira a sua conta.",
            "Toque em JOGAR AGORA. Na primeira vez, crie sua conta digitando /registrar e uma senha. Depois, entre sempre com /login e a sua senha.",
            "Os botões são os de sempre do GTA: o controle da esquerda anda, arrastar a tela gira a câmera e os botões da direita miram, atiram, correm e entram no carro. Para falar e usar comandos, toque no chat e digite /ajuda. Bom jogo!"
    };

    private static final int[] IMAGES = {
            R.drawable.ic_data_missing,
            R.drawable.ic_data_missing,
            R.drawable.ic_pencil_edit,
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
        btnNext.setText(step == TITLES.length - 1 ? "Começar a jogar" : "Próximo");
    }
}
