package com.glory.launcher.util;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

// L2 (ideia 3): botao "Entrar no Discord".
// Abre o convite do Discord do Nexus RP. Se o app Discord estiver
// instalado, abre dentro dele; senao, abre no navegador.
// O convite leva ao servidor - la dentro o jogador entra no canal de
// voz "Jogando RP". Nao existe deep link direto para o canal de voz
// sem o ID numerico do canal (nao foi informado), por isso o botao
// usa so o convite, sem inventar ID nenhum.
public class DiscordHelper {

    public static final String DISCORD_INVITE_URL = "https://discord.gg/SDWMWJ7YEV";
    public static final String DISCORD_PACKAGE = "com.discord";

    public static void openDiscord(Context context) {
        if (context == null) return;
        try {
            Intent appIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_INVITE_URL));
            appIntent.setPackage(DISCORD_PACKAGE);
            context.startActivity(appIntent);
        } catch (ActivityNotFoundException e) {
            // Sem o app Discord: abre o convite no navegador.
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_INVITE_URL)));
            } catch (Exception e2) {
                Toast.makeText(context, "Nao foi possivel abrir o Discord", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
