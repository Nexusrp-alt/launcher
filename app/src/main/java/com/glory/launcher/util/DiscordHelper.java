package com.glory.launcher.util;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

// Botao "Entrar no Discord" / "Voz no Discord".
// Abre o convite do Discord do Nexus RP. Se o app Discord estiver
// instalado, abre dentro dele; senao, abre no navegador.
public class DiscordHelper {

    public static final String DISCORD_INVITE_URL = "https://discord.gg/SDWMWJ7YEV";
    public static final String DISCORD_PACKAGE = "com.discord";

    // B8: canal de voz direto. Para ligar, basta preencher os dois IDs
    // numericos abaixo (pegar no Discord: Configuracoes > Avancado >
    // Modo desenvolvedor, depois botao direito no servidor/canal >
    // Copiar ID). Com os IDs, openVoiceChannel() abre direto no canal
    // de voz; sem eles, abre o convite do servidor (comportamento atual,
    // sem inventar ID nenhum).
    public static final String DISCORD_GUILD_ID = "";        // <- ID do servidor Nexus RP
    public static final String DISCORD_VOICE_CHANNEL_ID = ""; // <- ID do canal de voz

    public static void openDiscord(Context context) {
        openUrl(context, DISCORD_INVITE_URL);
    }

    /** Voz com outros jogadores: canal de voz do Discord (B3/B8).
     *  Dentro do jogo nao existe voz (servidor sem plugin). */
    public static void openVoiceChannel(Context context) {
        if (DISCORD_GUILD_ID != null && !DISCORD_GUILD_ID.isEmpty()
                && DISCORD_VOICE_CHANNEL_ID != null && !DISCORD_VOICE_CHANNEL_ID.isEmpty()) {
            openUrl(context, "https://discord.com/channels/"
                    + DISCORD_GUILD_ID + "/" + DISCORD_VOICE_CHANNEL_ID);
        } else {
            openUrl(context, DISCORD_INVITE_URL);
        }
    }

    private static void openUrl(Context context, String url) {
        if (context == null || url == null || url.isEmpty()) return;
        try {
            Intent appIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            appIntent.setPackage(DISCORD_PACKAGE);
            context.startActivity(appIntent);
        } catch (ActivityNotFoundException e) {
            // Sem o app Discord: abre no navegador.
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e2) {
                Toast.makeText(context, "Nao foi possivel abrir o Discord", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
