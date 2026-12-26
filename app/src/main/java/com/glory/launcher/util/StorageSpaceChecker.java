package com.glory.launcher.util;

import android.os.StatFs;

import com.glory.Config;
import com.glory.launcher.network.model.LauncherManifest;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * Ideia 2 (PESQUISA-MELHORIAS-20261210, Parte 2, item 2): aviso de espaco
 * livre ANTES do download.
 *
 * A conta de espaco necessario e a MESMA que o DataDownloadService ja usa
 * dentro do pipeline (zip + tamanho extraido do manifest + margem): ela foi
 * trazida para ca para a tela de download avisar antes de comecar, em vez
 * de o jogador so descobrir no meio do download. O servico mantem a
 * propria checagem como rede de seguranca (o espaco pode mudar enquanto
 * o download roda).
 *
 * Nao pede permissao nova: StatFs so le o espaco livre do diretorio dos
 * dados, que o launcher ja usa.
 */
public class StorageSpaceChecker {

    /** Margem de seguranca usada pelo servico (100 MB). */
    public static final long EXTRA_SAFETY_BYTES = 100 * 1024 * 1024L;

    /** Reserva extra do .7z: durante a extracao os OBBs e os dados ja
     *  extraidos ocupam o disco ao mesmo tempo (ver DataDownloadService). */
    public static final long SEVEN_Z_EXTRA_BYTES = 256 * 1024 * 1024L;

    /** Espaco necessario para baixar e instalar os dados do manifest:
     *  soma dos zips + extractedSize do manifest + 100 MB (+ 256 MB se
     *  algum arquivo for .7z). Se o manifest nao trouxer o tamanho de um
     *  arquivo (size == 0), ele conta como 0 aqui — o servico consulta o
     *  tamanho real por HEAD e checa de novo antes de baixar. */
    public static long requiredBytes(LauncherManifest.DataInfo dataInfo,
                                     List<LauncherManifest.DataFile> files) {
        long totalZipBytes = 0;
        boolean hasSevenZ = false;
        if (files != null) {
            for (LauncherManifest.DataFile df : files) {
                if (df == null) continue;
                if (df.getSize() > 0) totalZipBytes += df.getSize();
                if (df.getName() != null
                        && df.getName().toLowerCase(Locale.US).endsWith(".7z")) {
                    hasSevenZ = true;
                }
            }
        }
        long extractedSize = dataInfo != null ? dataInfo.getExtractedSize() : 0;
        long needed = totalZipBytes + extractedSize + EXTRA_SAFETY_BYTES;
        if (hasSevenZ) needed += SEVEN_Z_EXTRA_BYTES;
        return needed;
    }

    /** Ciclo3: mesma conta descontando o que ja foi baixado e esta no
     *  disco (o espaco livre ja exclui esses bytes; cobrar o zip inteiro
     *  de novo barrava quem ja tinha baixado com espaco suficiente).
     *  O desconto tem teto no tamanho total dos zips: nunca desconta o
     *  tamanho extraido nem as margens. Extraido parcial ja no disco
     *  nao e descontado (conservador, de proposito). */
    public static long requiredBytes(LauncherManifest.DataInfo dataInfo,
                                     List<LauncherManifest.DataFile> files,
                                     long alreadyDownloadedBytes) {
        long totalZipBytes = 0;
        if (files != null) {
            for (LauncherManifest.DataFile df : files) {
                if (df != null && df.getSize() > 0) totalZipBytes += df.getSize();
            }
        }
        long discount = Math.min(Math.max(0L, alreadyDownloadedBytes), totalZipBytes);
        return Math.max(0L, requiredBytes(dataInfo, files) - discount);
    }

    /** Atalho: mesma conta a partir do manifest inteiro. Devolve 0 se nao
     *  houver manifest (quem chama decide o que fazer — o servico mostra
     *  erro de manifest e a tela deixa o servico decidir). */
    public static long requiredBytes(LauncherManifest manifest) {
        if (manifest == null || manifest.getData() == null) return 0;
        return requiredBytes(manifest.getData(), manifest.getData().getFiles());
    }

    /** Atalho com desconto do ja baixado (ver overload acima). */
    public static long requiredBytes(LauncherManifest manifest,
                                     long alreadyDownloadedBytes) {
        if (manifest == null || manifest.getData() == null) return 0;
        return requiredBytes(manifest.getData(), manifest.getData().getFiles(),
                alreadyDownloadedBytes);
    }

    /** Espaco livre em bytes no diretorio dos dados. Devolve -1 quando nao
     *  da para medir (nunca trava a tela: quem chama trata -1 como
     *  "nao deu para verificar" e deixa o servico checar de novo). */
    public static long freeBytes(File dir) {
        if (dir == null) return -1;
        try {
            StatFs statFs = new StatFs(dir.getAbsolutePath());
            return statFs.getAvailableBytes();
        } catch (Exception e) {
            return -1;
        }
    }

    /** Espaco livre no diretorio padrao dos dados do jogo. */
    public static long freeBytesInGameDir() {
        return freeBytes(new File(Config.GAME_PATH));
    }

    /** true quando ha espaco suficiente — ou quando nao deu para medir
     *  (free < 0). Nesse ultimo caso a tela nao bloqueia: o servico faz a
     *  checagem dele antes de baixar e mostra o erro se faltar espaco. */
    public static boolean hasEnoughSpace(File dir, long neededBytes) {
        if (neededBytes <= 0) return true;
        long free = freeBytes(dir);
        if (free < 0) return true;
        return free >= neededBytes;
    }

    /** Atalho para o diretorio padrao dos dados do jogo. */
    public static boolean hasEnoughSpaceInGameDir(long neededBytes) {
        return hasEnoughSpace(new File(Config.GAME_PATH), neededBytes);
    }
}
