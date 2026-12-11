package com.glory.launcher.util;

import com.glory.launcher.network.model.LauncherManifest;
import com.glory.launcher.services.DataDownloadService;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Ideia 1 (PESQUISA-MELHORIAS-20261210, Parte 2, item 1): verificar e
 * reparar os arquivos do jogo sem baixar tudo de novo.
 *
 * LIMITE HONESTO DO MANIFEST ATUAL: o manifest de hoje so tem UM arquivo
 * (o pacote "GTA San Andreas.7z", 1,7 GB, com SHA-256) e a lista
 * data.requiredFiles esta VAZIA — nao existe hash de nenhum arquivo
 * extraido. Por isso NAO da para baixar "so o arquivo extraido que
 * estragou": o servidor so hospeda o pacote inteiro. O que da para fazer
 * (e o que esta classe faz):
 *
 *  1. Conferir os dados INSTALADOS pelos arquivos-sentinela — os mesmos 4
 *     que MainActivity.hasRequiredGameFiles() ja usa (existencia +
 *     tamanho minimo). Arquivo ausente ou truncado = dado incompleto.
 *  2. Conferir o pacote EM CACHE (.nexus_tmp/) por tamanho + SHA-256 do
 *     manifest. Se o pacote em cache estiver valido, o reparo e so
 *     re-extrair — NAO baixa nada. So baixa de novo quando o pacote em
 *     cache falta ou esta corrompido (e ai baixa o pacote inteiro, porque
 *     nao existe fracionamento no servidor).
 *  3. Arquivos que so existem no APK do launcher (text/*.gxt, SAMP/,
 *     fontes) NAO sao verificados aqui: o SAMP.java ja os recria a cada
 *     entrada no jogo (copyMissingApkFiles).
 *
 * Para um reparo por arquivo extraido de verdade, o manifest precisaria
 * ganhar a lista requiredFiles com hash de cada arquivo extraido — isso
 * e mudanca de manifest/servidor, fora desta entrega.
 *
 * ATENCAO: verify() calcula SHA-256 de um arquivo de 1,7 GB — rode
 * SEMPRE numa thread de fundo (a VerifyRepairActivity ja faz isso), nunca
 * na thread da tela.
 */
public class GameDataVerifier {

    /** Arquivos-sentinela provados nos OBBs reais (mesmos valores de
     *  MainActivity.hasRequiredGameFiles): caminho relativo a pasta do
     *  jogo + tamanho minimo em bytes. */
    public static final String[][] SENTINELS = {
            {"anim/ped.ifp", "1000000"},
            {"models/effects.fxp", "500000"},
            {"data/gta.dat", "1000"},
            {"texdb/gta3.img", "100000000"}
    };

    /** Estado do pacote em cache (.nexus_tmp/) em relacao ao manifest. */
    public enum CachedZipStatus {
        /** Nenhum pacote em cache: o reparo precisa baixar. */
        ABSENT,
        /** Tamanho e SHA-256 conferem: o reparo e so re-extrair. */
        VALID,
        /** Tamanho diferente do manifest (lixo ou manifest trocou). */
        WRONG_SIZE,
        /** Tamanho certo, SHA-256 errado: pacote corrompido. */
        WRONG_SHA,
        /** Tamanho certo mas o manifest nao traz SHA-256: nao da para
         *  provar, mas o servico aceita extrair (a extracao confere
         *  tamanho + CRC32 de cada entrada). */
        NO_HASH
    }

    public static class Result {
        /** true quando nao deu para ler o manifest (sem internet e sem
         *  cache, por exemplo). Nesse caso needsRepair e false: sem
         *  manifest nao da para saber o que reparar. */
        public boolean manifestError = false;
        /** true quando todos os sentinelas existem com tamanho minimo. */
        public boolean installedOk = false;
        /** Descricao de cada sentinela que falta ou esta incompleto. */
        public List<String> missing = new ArrayList<>();
        /** Estado do pacote em cache (o mais critico, se houver mais de
         *  um arquivo no manifest). */
        public CachedZipStatus zipStatus = CachedZipStatus.ABSENT;
        /** Nome do pacote avaliado ("" quando o manifest nao tem arquivos). */
        public String zipName = "";
        /** true quando ha algo para reparar (sentinela faltando). */
        public boolean needsRepair = false;
        /** Resumo pronto para mostrar na tela, em portugues sem acentos. */
        public String summary = "";
    }

    /** Verifica os dados instalados na pasta do jogo contra o manifest.
     *  Roda em thread de fundo (calcula SHA-256 do pacote em cache). */
    public static Result verify(File gameDir, LauncherManifest manifest) {
        Result result = new Result();

        if (gameDir == null || manifest == null || manifest.getData() == null) {
            result.manifestError = true;
            result.summary = "Nao foi possivel ler as informacoes do jogo. "
                    + "Verifique a internet e tente de novo.";
            return result;
        }

        // 1. Dados instalados: sentinelas (existencia + tamanho minimo).
        for (String[] sentinel : SENTINELS) {
            File f = new File(gameDir, sentinel[0]);
            long minBytes;
            try {
                minBytes = Long.parseLong(sentinel[1]);
            } catch (NumberFormatException e) {
                minBytes = 1;
            }
            if (f == null || !f.isFile() || f.length() < minBytes) {
                result.missing.add(sentinel[0] + " (falta ou incompleto)");
            }
        }
        result.installedOk = result.missing.isEmpty();

        // 2. Pacote em cache: tamanho + SHA-256 do manifest.
        File tmpDir = new File(gameDir, ".nexus_tmp");
        List<LauncherManifest.DataFile> files = manifest.getData().getFiles();
        if (files == null || files.isEmpty()) {
            result.zipStatus = CachedZipStatus.ABSENT;
        } else {
            result.zipStatus = CachedZipStatus.VALID;
            for (LauncherManifest.DataFile df : files) {
                if (df == null || df.getName() == null) continue;
                result.zipName = df.getName();
                File zip = new File(tmpDir, df.getName());
                if (!zip.exists() || !zip.isFile()) {
                    result.zipStatus = CachedZipStatus.ABSENT;
                    break;
                }
                if (df.getSize() > 0 && zip.length() != df.getSize()) {
                    result.zipStatus = CachedZipStatus.WRONG_SIZE;
                    break;
                }
                String sha = df.getSha256();
                if (sha == null || sha.trim().isEmpty()) {
                    result.zipStatus = CachedZipStatus.NO_HASH;
                    continue;
                }
                if (!DataDownloadService.verifySha256(zip, sha)) {
                    result.zipStatus = CachedZipStatus.WRONG_SHA;
                    break;
                }
                result.zipStatus = CachedZipStatus.VALID;
            }
        }

        result.needsRepair = !result.installedOk;
        result.summary = buildSummary(result);
        return result;
    }

    private static String buildSummary(Result result) {
        StringBuilder sb = new StringBuilder();
        if (result.installedOk) {
            sb.append("Arquivos do jogo OK. Nenhum arquivo faltando.");
        } else {
            sb.append("Arquivos incompletos. Faltando ou estragado:\n");
            for (String m : result.missing) {
                sb.append("- ").append(m).append("\n");
            }
        }
        switch (result.zipStatus) {
            case VALID:
                sb.append("\nPacote baixado em cache OK (")
                        .append(result.zipName)
                        .append("). O reparo nao precisa baixar nada, so extrair de novo.");
                break;
            case NO_HASH:
                sb.append("\nPacote em cache encontrado, mas sem codigo de verificacao no manifest.");
                break;
            case ABSENT:
                sb.append("\nPacote nao esta em cache: o reparo vai precisar baixar os dados.");
                break;
            case WRONG_SIZE:
                sb.append("\nPacote em cache com tamanho errado (corrompido): o reparo vai baixar de novo.");
                break;
            case WRONG_SHA:
                sb.append("\nPacote em cache corrompido (SHA-256 nao confere): o reparo vai baixar de novo.");
                break;
            default:
                break;
        }
        return sb.toString();
    }
}
