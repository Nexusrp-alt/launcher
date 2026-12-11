package com.glory.launcher.dialogs;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.glory.game.BuildConfig;
import com.glory.launcher.Preferences;
import com.glory.launcher.network.ManifestManager;
import com.glory.launcher.network.model.LauncherManifest;

import java.util.List;

// L2 (ideia 7): telinha "O que ha de novo".
// As novidades vem do campo "changelog" do manifest.json (o unico
// arquivo remoto que funciona - o backend antigo de noticias
// /nexus/news.json esta morto: Config.API_LINK hoje aponta para o
// convite do Discord, nao para uma API). Nenhum backend novo.
// O dialogo automatico so aparece uma vez, e so quando o changelog
// e da versao instalada (versionCode == BuildConfig.VERSION_CODE).
public class WhatsNewDialog {

    public static void showIfNeeded(Activity activity, LauncherManifest manifest) {
        if (activity == null || activity.isFinishing()) return;
        if (manifest == null || manifest.getChangelog() == null) return;
        LauncherManifest.Changelog changelog = manifest.getChangelog();
        if (changelog.getVersionCode() <= 0) return;
        if (changelog.getVersionCode() != BuildConfig.VERSION_CODE) return;
        if (Preferences.getInt(activity, Preferences.LAST_NEWS_VERSION, 0) >= changelog.getVersionCode()) return;
        Preferences.putInt(activity, Preferences.LAST_NEWS_VERSION, changelog.getVersionCode());
        show(activity, changelog);
    }

    // Botao "O que ha de novo": usa o manifest em cache; se nao houver,
    // busca na internet e mostra quando chegar.
    public static void showFromCacheOrFetch(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        LauncherManifest cached = ManifestManager.getInstance().getCachedManifest();
        if (cached != null && cached.getChangelog() != null) {
            show(activity, cached.getChangelog());
            return;
        }
        ManifestManager.getInstance().fetchManifest(activity, new ManifestManager.ManifestCallback() {
            @Override
            public void onSuccess(LauncherManifest manifest) {
                if (manifest != null && manifest.getChangelog() != null) {
                    show(activity, manifest.getChangelog());
                } else {
                    Toast.makeText(activity, "Sem novidades no momento", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(Exception exception, LauncherManifest fallbackManifest) {
                if (fallbackManifest != null && fallbackManifest.getChangelog() != null) {
                    show(activity, fallbackManifest.getChangelog());
                } else {
                    Toast.makeText(activity, "Nao foi possivel carregar as novidades", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    public static void show(Context context, LauncherManifest.Changelog changelog) {
        if (context == null || changelog == null) return;
        List<String> items = changelog.getItems();
        if (items == null || items.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String item : items) {
            if (item == null || item.isEmpty()) continue;
            sb.append("\u2022 ").append(item).append("\n");
        }
        if (sb.length() == 0) return;
        String versionName = changelog.getVersionName();
        String title = "O que ha de novo";
        if (versionName != null && !versionName.isEmpty()) {
            title += " na v" + versionName;
        }
        new AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(sb.toString().trim())
                .setPositiveButton("Fechar", null)
                .show();
    }
}
