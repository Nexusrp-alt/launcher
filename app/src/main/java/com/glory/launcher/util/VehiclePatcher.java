package com.glory.launcher.util;

import android.content.Context;
import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Veiculos brasileiros proprios do Nexus (v1.15): entrega embutida no APK.
 *
 * Os modelos proprios (moto no slot 468/sanchez e carro no slot
 * 562/elegy) viajam dentro do APK em assets/nexus-vehicles/ e este
 * patcher substitui as entradas sanchez.dff/elegy.dff dentro do
 * texdb/gta3.img ja instalado no celular. Nao ha download extra e os
 * dados do jogo nao sao rebaixados.
 *
 * Formato do IMG (confirmado na pesquisa tecnica e no gta3.img real):
 * IMG v2 "VER2" + numero de entradas (u32 LE); diretorio de entradas de
 * 32 bytes (offset em setores u32 LE, tamanho em setores u16 LE
 * "streaming", u16 LE "archive" = 0 nos originais, nome de 24 bytes com
 * NUL); dados crus alinhados a setores de 2048 bytes, justos e em ordem.
 *
 * Seguranca do jogador acima de tudo:
 *  - Idempotente: se as duas entradas ja sao os DFFs do APK (conferencia
 *    estrutural + SHA-256 das entradas), nao refaz nada; so garante o
 *    marcador de versao ao lado do IMG.
 *  - Rebuild em streaming para arquivo temporario no mesmo diretorio
 *    (o IMG tem ~283 MB e NUNCA e carregado inteiro na RAM), conferencia
 *    do resultado e troca por rename, com o IMG anterior guardado
 *    durante a troca para rollback imediato se algo falhar.
 *  - Backup das entradas originais (sanchez/elegy) em
 *    texdb/.nexus-vehicle-backup/ antes da primeira substituicao.
 *  - Qualquer falha (IMG ausente/invalido, entradas nao encontradas,
 *    espaco insuficiente, asset invalido, erro de IO) devolve um Result
 *    de falha e NAO lanca excecao: o jogo abre com os modelos originais.
 *    Nada dos dados do jogador e apagado.
 *  - Espaco: o rebuild precisa de uma copia temporaria do IMG
 *    (~283 MB + margem) livre durante a aplicacao; sem isso o patch e
 *    pulado (SKIPPED_NO_SPACE) e tentado de novo numa proxima abertura.
 *
 * Convivencia com o verificador/reparo (conflito provado do manifest):
 * o manifest lista texdb/gta3.img em requiredFiles com tamanho+SHA-256
 * do ORIGINAL. Depois do patch o IMG muda de tamanho/hash de proposito.
 * isAcceptedPatchedImg() e a regra unica que GameDataVerifier e o reparo
 * seletivo do DataDownloadService usam para aceitar o IMG com patch
 * (marcador presente + tamanho confere + estrutura IMG valida e justa +
 * entradas dos veiculos com os setores registrados). Se o reparo
 * restaurar o IMG original, ensurePatch() reaplica o patch em seguida
 * (o servico chama no fim do reparo/extracao e o fluxo de jogar chama
 * antes de lancar o jogo).
 */
public final class VehiclePatcher {

    private static final String TAG = "NexusVehiclePatch";

    /** Versao do patch de veiculos embutido neste APK. Subir quando os
     *  DFFs dos assets mudarem depois de ja publicados (o marcador no
     *  celular guarda a versao aplicada). */
    public static final int PATCH_VERSION = 1;

    /** Caminho do IMG dentro da pasta do jogo (o mesmo do manifest). */
    public static final String IMG_RELATIVE_PATH = "texdb/gta3.img";

    private static final String ASSET_DIR = "nexus-vehicles/";
    private static final String MARKER_NAME = ".nexus-vehicle-patch";
    private static final String BACKUP_DIR_NAME = ".nexus-vehicle-backup";
    private static final String IMG_NAME = "gta3.img";
    private static final String TMP_NAME = "gta3.img.nexus_new";
    private static final String OLD_NAME = "gta3.img.nexus_old";

    private static final int SECTOR = 2048;
    private static final int ENTRY_SIZE = 32;
    private static final int NAME_SIZE = 24;
    private static final int MAX_ENTRIES = 200000;
    private static final long MAX_DFF_BYTES = 32L * 1024 * 1024;
    private static final long SPACE_MARGIN_BYTES = 16L * 1024 * 1024;
    private static final int BUFFER = 64 * 1024;
    private static final byte[] ZEROS = new byte[8192];

    /** Trava unica: patch, verificacao de aceitacao e troca de arquivo
     *  nunca rodam ao mesmo tempo dentro do processo. */
    private static final Object LOCK = new Object();

    public enum Result {
        /** Patch ja estava aplicado (nada foi refeito). */
        ALREADY_APPLIED,
        /** Patch aplicado agora com sucesso. */
        APPLIED,
        /** Sem gta3.img instalado: nada a fazer (jogo abre normal). */
        SKIPPED_NO_IMG,
        /** IMG invalido ou sem as entradas dos veiculos. */
        SKIPPED_INVALID_IMG,
        /** Sem espaco livre para o rebuild temporario. */
        SKIPPED_NO_SPACE,
        /** Falha inesperada; dados originais preservados. */
        FAILED
    }

    private VehiclePatcher() {
    }

    // ------------------------------------------------------------------
    // API publica
    // ------------------------------------------------------------------

    /**
     * true quando vale mostrar "preparando veiculos" e chamar
     * ensurePatch(): IMG presente e valido, patch ainda nao aplicado e
     * espaco suficiente. Qualquer duvida devolve false (o jogo abre com
     * os modelos originais, sem travar o jogador).
     */
    public static boolean needsPatch(Context context, File gameDir) {
        synchronized (LOCK) {
            try {
                if (context == null || gameDir == null) return false;
                File img = imgFile(gameDir);
                if (!img.isFile() || img.length() < SECTOR) return false;
                AssetInfo[] assets = loadAssets(context);
                ImgDirectory dir = parseDirectory(img);
                if (!hasEntries(dir, assets)) return false;
                if (isApplied(img, dir, assets)) return false;
                long needed = rebuiltSize(dir, assets) + SPACE_MARGIN_BYTES;
                long free = StorageSpaceChecker.freeBytes(img.getParentFile());
                if (free >= 0 && free < needed) {
                    Log.w(TAG, "Sem espaco para o patch de veiculos: livre="
                            + free + " necessario=" + needed);
                    return false;
                }
                return true;
            } catch (Exception e) {
                Log.w(TAG, "needsPatch falhou, seguindo sem patch: " + e.getMessage());
                return false;
            }
        }
    }

    /**
     * Garante o patch aplicado. Roda em thread de fundo (rebuild de
     * ~283 MB em streaming). Nunca lanca excecao e nunca apaga dados:
     * em qualquer falha o IMG original continua no lugar.
     */
    public static Result ensurePatch(Context context, File gameDir) {
        synchronized (LOCK) {
            File tmp = null;
            try {
                if (context == null || gameDir == null) return Result.FAILED;
                File img = imgFile(gameDir);
                File texdbDir = img.getParentFile();
                if (texdbDir == null) return Result.FAILED;
                recoverInterruptedSwap(texdbDir, img);

                if (!img.isFile() || img.length() < SECTOR) {
                    Log.i(TAG, "gta3.img ausente, patch de veiculos pulado.");
                    return Result.SKIPPED_NO_IMG;
                }

                AssetInfo[] assets = loadAssets(context);
                ImgDirectory dir;
                try {
                    dir = parseDirectory(img);
                } catch (IOException e) {
                    Log.w(TAG, "gta3.img invalido, patch pulado: " + e.getMessage());
                    return Result.SKIPPED_INVALID_IMG;
                }
                if (!hasEntries(dir, assets)) {
                    Log.w(TAG, "Entradas sanchez.dff/elegy.dff nao encontradas no IMG.");
                    return Result.SKIPPED_INVALID_IMG;
                }

                if (isApplied(img, dir, assets)) {
                    // Ja aplicado (ex.: marcador apagado ou dados
                    // restaurados com patch): so regrava o marcador.
                    writeMarker(texdbDir, img, assets);
                    return Result.ALREADY_APPLIED;
                }

                long newSize = rebuiltSize(dir, assets);
                long free = StorageSpaceChecker.freeBytes(texdbDir);
                if (free >= 0 && free < newSize + SPACE_MARGIN_BYTES) {
                    Log.w(TAG, "Sem espaco para o patch de veiculos: livre="
                            + free + " necessario=" + (newSize + SPACE_MARGIN_BYTES));
                    return Result.SKIPPED_NO_SPACE;
                }

                backupOriginalEntries(texdbDir, img, dir, assets);

                tmp = new File(texdbDir, TMP_NAME);
                if (tmp.exists()) tmp.delete();
                rebuild(context, img, dir, assets, tmp);
                verifyRebuilt(tmp, dir, assets, newSize);

                // Troca com rollback: original vira .nexus_old, o novo
                // entra no lugar e so entao o antigo e apagado. Se o
                // processo morrer no meio, recoverInterruptedSwap()
                // resolve na proxima abertura.
                File old = new File(texdbDir, OLD_NAME);
                if (old.exists()) old.delete();
                if (!img.renameTo(old)) {
                    throw new IOException("Nao foi possivel guardar o IMG original");
                }
                if (!tmp.renameTo(img)) {
                    old.renameTo(img);
                    throw new IOException("Nao foi possivel instalar o IMG com patch");
                }
                tmp = null;

                try {
                    ImgDirectory check = parseDirectory(img);
                    if (!isApplied(img, check, assets)) {
                        throw new IOException("IMG com patch nao conferiu apos a troca");
                    }
                } catch (Exception e) {
                    // Rollback completo: volta o IMG original.
                    img.delete();
                    old.renameTo(img);
                    throw e;
                }
                old.delete();
                writeMarker(texdbDir, img, assets);
                Log.i(TAG, "Patch de veiculos v" + PATCH_VERSION
                        + " aplicado (IMG " + img.length() + " bytes).");
                return Result.APPLIED;
            } catch (Exception e) {
                Log.e(TAG, "Patch de veiculos falhou; jogo abre com modelos "
                        + "originais: " + e.getMessage());
                if (tmp != null && tmp.exists()) tmp.delete();
                return Result.FAILED;
            }
        }
    }

    /**
     * Regra do verificador/reparo: o IMG com patch e aceito (nao e
     * "corrompido") quando o marcador existe, o tamanho do IMG confere
     * com o marcador, a estrutura IMG e valida e justa (sem buracos,
     * terminando exatamente no fim do arquivo) e as entradas dos
     * veiculos tem os setores registrados no marcador. Sem marcador ou
     * com qualquer divergencia devolve false e o verificador volta a
     * cobrar tamanho+SHA-256 do original do manifest.
     */
    public static boolean isAcceptedPatchedImg(File gameDir) {
        synchronized (LOCK) {
            try {
                if (gameDir == null) return false;
                File img = imgFile(gameDir);
                File texdbDir = img.getParentFile();
                if (texdbDir == null || !img.isFile()) return false;
                Properties marker = readMarker(texdbDir);
                if (marker == null) return false;
                int version = parseInt(marker.getProperty("version"), 0);
                long imgSize = parseLong(marker.getProperty("imgSize"), -1);
                int sanchezSectors = parseInt(marker.getProperty("sanchezSectors"), -1);
                int elegySectors = parseInt(marker.getProperty("elegySectors"), -1);
                if (version < 1 || imgSize != img.length()
                        || sanchezSectors <= 0 || elegySectors <= 0) {
                    return false;
                }
                ImgDirectory dir = parseDirectory(img);
                long expectedSector = dirSectors(dir.count);
                for (int i = 0; i < dir.count; i++) {
                    if (dir.sectors[i] > 0 && dir.offsets[i] != expectedSector) {
                        return false;
                    }
                    expectedSector += dir.sectors[i];
                }
                if (expectedSector * SECTOR != img.length()) return false;
                return entrySectorsMatch(dir, "sanchez.dff", sanchezSectors)
                        && entrySectorsMatch(dir, "elegy.dff", elegySectors);
            } catch (Exception e) {
                Log.w(TAG, "isAcceptedPatchedImg falhou: " + e.getMessage());
                return false;
            }
        }
    }

    // ------------------------------------------------------------------
    // Assets do APK
    // ------------------------------------------------------------------

    private static class AssetInfo {
        String entryName;
        String assetPath;
        long size;
        String sha256;
        int sectors;
    }

    private static AssetInfo[] loadAssets(Context context) throws IOException {
        AssetInfo sanchez = loadAsset(context, "sanchez.dff");
        AssetInfo elegy = loadAsset(context, "elegy.dff");
        return new AssetInfo[]{sanchez, elegy};
    }

    /** Le o DFF do APK em streaming: tamanho, SHA-256 e validacao do
     *  chunk raiz RenderWare (clump 0x10). Asset invalido aborta o
     *  patch antes de tocar no IMG. */
    private static AssetInfo loadAsset(Context context, String entryName) throws IOException {
        AssetInfo info = new AssetInfo();
        info.entryName = entryName;
        info.assetPath = ASSET_DIR + entryName;
        MessageDigest digest = newSha256();
        byte[] head = new byte[12];
        int headRead = 0;
        long size = 0;
        byte[] buffer = new byte[BUFFER];
        InputStream in = context.getAssets().open(info.assetPath);
        try {
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (headRead < head.length) {
                    int copy = Math.min(head.length - headRead, read);
                    System.arraycopy(buffer, 0, head, headRead, copy);
                    headRead += copy;
                }
                digest.update(buffer, 0, read);
                size += read;
                if (size > MAX_DFF_BYTES) {
                    throw new IOException("DFF grande demais: " + entryName);
                }
            }
        } finally {
            in.close();
        }
        if (size < 12 || readU32LE(head, 0) != 0x10L) {
            throw new IOException("DFF invalido (sem clump RenderWare): " + entryName);
        }
        long rootPayload = readU32LE(head, 4);
        if (rootPayload <= 0 || 12 + rootPayload > size) {
            throw new IOException("DFF truncado: " + entryName);
        }
        info.size = size;
        info.sha256 = toHex(digest.digest());
        info.sectors = (int) ((size + SECTOR - 1) / SECTOR);
        if (info.sectors < 1) info.sectors = 1;
        return info;
    }

    // ------------------------------------------------------------------
    // Diretorio do IMG
    // ------------------------------------------------------------------

    private static class ImgDirectory {
        int count;
        String[] names;
        byte[][] rawNames;
        long[] offsets;
        int[] sectors;
        int[] archiveSectors;
        long fileLength;
    }

    private static ImgDirectory parseDirectory(File img) throws IOException {
        long length = img.length();
        if (length < 8 + ENTRY_SIZE) {
            throw new IOException("IMG pequeno demais: " + length);
        }
        RandomAccessFile raf = new RandomAccessFile(img, "r");
        try {
            byte[] header = new byte[8];
            raf.readFully(header);
            if (header[0] != 'V' || header[1] != 'E'
                    || header[2] != 'R' || header[3] != '2') {
                throw new IOException("IMG sem magic VER2");
            }
            long countLong = readU32LE(header, 4);
            if (countLong < 1 || countLong > MAX_ENTRIES) {
                throw new IOException("IMG com numero de entradas invalido: " + countLong);
            }
            int count = (int) countLong;
            long dirBytes = 8L + (long) count * ENTRY_SIZE;
            if (dirBytes > length) {
                throw new IOException("IMG truncado no diretorio");
            }
            byte[] raw = new byte[count * ENTRY_SIZE];
            raf.readFully(raw);

            ImgDirectory dir = new ImgDirectory();
            dir.count = count;
            dir.names = new String[count];
            dir.rawNames = new byte[count][];
            dir.offsets = new long[count];
            dir.sectors = new int[count];
            dir.archiveSectors = new int[count];
            dir.fileLength = length;
            long firstDataSector = dirSectors(count);
            for (int i = 0; i < count; i++) {
                int off = i * ENTRY_SIZE;
                dir.offsets[i] = readU32LE(raw, off);
                dir.sectors[i] = readU16LE(raw, off + 4);
                dir.archiveSectors[i] = readU16LE(raw, off + 6);
                byte[] nameBytes = new byte[NAME_SIZE];
                System.arraycopy(raw, off + 8, nameBytes, 0, NAME_SIZE);
                dir.rawNames[i] = nameBytes;
                dir.names[i] = decodeName(nameBytes);
                if (dir.names[i].isEmpty()) {
                    throw new IOException("IMG com entrada sem nome no indice " + i);
                }
                if (dir.sectors[i] > 0) {
                    if (dir.offsets[i] < firstDataSector) {
                        throw new IOException("IMG com entrada sobre o diretorio: "
                                + dir.names[i]);
                    }
                    long end = (dir.offsets[i] + dir.sectors[i]) * SECTOR;
                    if (end > length) {
                        throw new IOException("IMG truncado na entrada " + dir.names[i]);
                    }
                }
            }
            return dir;
        } finally {
            raf.close();
        }
    }

    private static long dirSectors(int count) {
        long dirBytes = 8L + (long) count * ENTRY_SIZE;
        return (dirBytes + SECTOR - 1) / SECTOR;
    }

    private static String decodeName(byte[] nameBytes) {
        int len = 0;
        while (len < nameBytes.length && nameBytes[len] != 0) len++;
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append((char) (nameBytes[i] & 0xFF));
        }
        return sb.toString();
    }

    private static List<Integer> matchingIndices(ImgDirectory dir, String entryName) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < dir.count; i++) {
            if (entryName.equalsIgnoreCase(dir.names[i])) result.add(i);
        }
        return result;
    }

    private static boolean hasEntries(ImgDirectory dir, AssetInfo[] assets) {
        for (AssetInfo asset : assets) {
            if (matchingIndices(dir, asset.entryName).isEmpty()) return false;
        }
        return true;
    }

    private static boolean entrySectorsMatch(ImgDirectory dir, String entryName, int sectors) {
        List<Integer> indices = matchingIndices(dir, entryName);
        if (indices.isEmpty()) return false;
        for (int index : indices) {
            if (dir.sectors[index] != sectors) return false;
        }
        return true;
    }

    private static AssetInfo assetFor(AssetInfo[] assets, String entryName) {
        for (AssetInfo asset : assets) {
            if (asset.entryName.equalsIgnoreCase(entryName)) return asset;
        }
        return null;
    }

    /** Tamanho final do IMG depois do rebuild (diretorio + entradas
     *  justas, com os DFFs novos no lugar dos antigos). */
    private static long rebuiltSize(ImgDirectory dir, AssetInfo[] assets) {
        long sectors = dirSectors(dir.count);
        for (int i = 0; i < dir.count; i++) {
            AssetInfo asset = assetFor(assets, dir.names[i]);
            sectors += asset != null ? asset.sectors : dir.sectors[i];
        }
        return sectors * SECTOR;
    }

    /** Conferencia forte de "ja aplicado": as entradas dos veiculos tem
     *  exatamente os setores e o SHA-256 dos DFFs do APK. */
    private static boolean isApplied(File img, ImgDirectory dir, AssetInfo[] assets)
            throws IOException {
        for (AssetInfo asset : assets) {
            List<Integer> indices = matchingIndices(dir, asset.entryName);
            if (indices.isEmpty()) return false;
            for (int index : indices) {
                if (dir.sectors[index] != asset.sectors) return false;
                String hash = hashImgEntry(img, dir, index, asset.size);
                if (!asset.sha256.equals(hash)) return false;
            }
        }
        return true;
    }

    private static String hashImgEntry(File img, ImgDirectory dir, int index, long exactBytes)
            throws IOException {
        if (exactBytes > (long) dir.sectors[index] * SECTOR) return null;
        MessageDigest digest = newSha256();
        RandomAccessFile raf = new RandomAccessFile(img, "r");
        try {
            raf.seek(dir.offsets[index] * SECTOR);
            byte[] buffer = new byte[BUFFER];
            long remaining = exactBytes;
            while (remaining > 0) {
                int want = (int) Math.min(buffer.length, remaining);
                int read = raf.read(buffer, 0, want);
                if (read < 0) throw new IOException("IMG terminou no meio da entrada");
                digest.update(buffer, 0, read);
                remaining -= read;
            }
        } finally {
            raf.close();
        }
        return toHex(digest.digest());
    }

    // ------------------------------------------------------------------
    // Rebuild em streaming
    // ------------------------------------------------------------------

    private static void rebuild(Context context, File img, ImgDirectory dir,
                                AssetInfo[] assets, File tmp) throws IOException {
        long[] newOffsets = new long[dir.count];
        int[] newSectors = new int[dir.count];
        long nextSector = dirSectors(dir.count);
        for (int i = 0; i < dir.count; i++) {
            AssetInfo asset = assetFor(assets, dir.names[i]);
            newSectors[i] = asset != null ? asset.sectors : dir.sectors[i];
            newOffsets[i] = nextSector;
            nextSector += newSectors[i];
        }

        FileOutputStream fos = new FileOutputStream(tmp);
        BufferedOutputStream out = new BufferedOutputStream(fos, BUFFER);
        RandomAccessFile raf = new RandomAccessFile(img, "r");
        try {
            // Cabecalho + diretorio (nomes crus preservados byte a byte),
            // com padding de zeros ate o primeiro setor de dados.
            byte[] head = new byte[(int) (dirSectors(dir.count) * SECTOR)];
            head[0] = 'V';
            head[1] = 'E';
            head[2] = 'R';
            head[3] = '2';
            writeU32LE(head, 4, dir.count);
            for (int i = 0; i < dir.count; i++) {
                int off = 8 + i * ENTRY_SIZE;
                writeU32LE(head, off, newOffsets[i]);
                writeU16LE(head, off + 4, newSectors[i]);
                AssetInfo asset = assetFor(assets, dir.names[i]);
                writeU16LE(head, off + 6, asset != null ? 0 : dir.archiveSectors[i]);
                System.arraycopy(dir.rawNames[i], 0, head, off + 8, NAME_SIZE);
            }
            out.write(head);

            byte[] buffer = new byte[BUFFER];
            for (int i = 0; i < dir.count; i++) {
                AssetInfo asset = assetFor(assets, dir.names[i]);
                if (asset != null) {
                    writeAsset(context, asset, out, buffer);
                } else if (dir.sectors[i] > 0) {
                    raf.seek(dir.offsets[i] * SECTOR);
                    copyExactly(raf, out, (long) dir.sectors[i] * SECTOR, buffer);
                }
            }
            out.flush();
            fos.getFD().sync();
        } finally {
            try {
                raf.close();
            } catch (IOException ignored) {
            }
            out.close();
        }
    }

    private static void writeAsset(Context context, AssetInfo asset,
                                   OutputStream out, byte[] buffer) throws IOException {
        long written = 0;
        InputStream in = context.getAssets().open(asset.assetPath);
        try {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                written += read;
            }
        } finally {
            in.close();
        }
        if (written != asset.size) {
            throw new IOException("Asset mudou durante o patch: " + asset.entryName);
        }
        long padding = (long) asset.sectors * SECTOR - written;
        writeZeros(out, padding);
    }

    private static void copyExactly(RandomAccessFile raf, OutputStream out,
                                    long bytes, byte[] buffer) throws IOException {
        long remaining = bytes;
        while (remaining > 0) {
            int want = (int) Math.min(buffer.length, remaining);
            int read = raf.read(buffer, 0, want);
            if (read < 0) throw new IOException("IMG original terminou no meio da copia");
            out.write(buffer, 0, read);
            remaining -= read;
        }
    }

    private static void writeZeros(OutputStream out, long bytes) throws IOException {
        long remaining = bytes;
        while (remaining > 0) {
            int want = (int) Math.min(ZEROS.length, remaining);
            out.write(ZEROS, 0, want);
            remaining -= want;
        }
    }

    /** Confere o IMG temporario antes da troca: mesma contagem e ordem
     *  de entradas, offsets justos, tamanho exato e DFFs novos com o
     *  SHA-256 dos assets. */
    private static void verifyRebuilt(File tmp, ImgDirectory original,
                                      AssetInfo[] assets, long expectedSize)
            throws IOException {
        if (tmp.length() != expectedSize) {
            throw new IOException("IMG reconstruido com tamanho errado: "
                    + tmp.length() + " != " + expectedSize);
        }
        ImgDirectory dir = parseDirectory(tmp);
        if (dir.count != original.count) {
            throw new IOException("IMG reconstruido com contagem de entradas diferente");
        }
        long expectedSector = dirSectors(dir.count);
        for (int i = 0; i < dir.count; i++) {
            if (!original.names[i].equals(dir.names[i])) {
                throw new IOException("IMG reconstruido com entrada fora de ordem: " + i);
            }
            if (dir.sectors[i] > 0 && dir.offsets[i] != expectedSector) {
                throw new IOException("IMG reconstruido com buraco na entrada "
                        + dir.names[i]);
            }
            expectedSector += dir.sectors[i];
        }
        if (expectedSector * SECTOR != tmp.length()) {
            throw new IOException("IMG reconstruido nao termina no fim do arquivo");
        }
        if (!isApplied(tmp, dir, assets)) {
            throw new IOException("DFFs novos nao conferem no IMG reconstruido");
        }
    }

    // ------------------------------------------------------------------
    // Backup das entradas originais, marcador e recuperacao
    // ------------------------------------------------------------------

    /** Guarda as entradas originais dos veiculos (bytes crus com o
     *  padding de setor) uma unica vez, antes da primeira substituicao.
     *  Se o backup ja existe, nao sobrescreve: ele guarda o original de
     *  verdade, mesmo apos atualizacoes futuras do patch. */
    private static void backupOriginalEntries(File texdbDir, File img,
                                              ImgDirectory dir, AssetInfo[] assets)
            throws IOException {
        File backupDir = new File(texdbDir, BACKUP_DIR_NAME);
        if (!backupDir.exists() && !backupDir.mkdirs()) {
            throw new IOException("Nao foi possivel criar a pasta de backup dos veiculos");
        }
        byte[] buffer = new byte[BUFFER];
        for (AssetInfo asset : assets) {
            File backup = new File(backupDir, asset.entryName + ".orig");
            if (backup.isFile() && backup.length() > 0) continue;
            int index = matchingIndices(dir, asset.entryName).get(0);
            File backupTmp = new File(backupDir, asset.entryName + ".orig.tmp");
            RandomAccessFile raf = new RandomAccessFile(img, "r");
            try {
                raf.seek(dir.offsets[index] * SECTOR);
                FileOutputStream fos = new FileOutputStream(backupTmp);
                BufferedOutputStream out = new BufferedOutputStream(fos, BUFFER);
                try {
                    copyExactly(raf, out, (long) dir.sectors[index] * SECTOR, buffer);
                    out.flush();
                    fos.getFD().sync();
                } finally {
                    out.close();
                }
            } finally {
                raf.close();
            }
            if (backup.exists()) backup.delete();
            if (!backupTmp.renameTo(backup)) {
                backupTmp.delete();
                throw new IOException("Nao foi possivel guardar o backup de "
                        + asset.entryName);
            }
        }
    }

    private static void writeMarker(File texdbDir, File img, AssetInfo[] assets) {
        try {
            Properties marker = new Properties();
            marker.setProperty("version", String.valueOf(PATCH_VERSION));
            marker.setProperty("imgSize", String.valueOf(img.length()));
            for (AssetInfo asset : assets) {
                String key = asset.entryName.startsWith("sanchez") ? "sanchez" : "elegy";
                marker.setProperty(key + "Sectors", String.valueOf(asset.sectors));
                marker.setProperty(key + "Sha256", asset.sha256);
            }
            File markerTmp = new File(texdbDir, MARKER_NAME + ".tmp");
            FileOutputStream fos = new FileOutputStream(markerTmp);
            try {
                marker.store(fos, "Nexus RP - patch de veiculos brasileiros");
                fos.flush();
                fos.getFD().sync();
            } finally {
                fos.close();
            }
            File markerFile = new File(texdbDir, MARKER_NAME);
            if (markerFile.exists()) markerFile.delete();
            if (!markerTmp.renameTo(markerFile)) {
                markerTmp.delete();
                Log.w(TAG, "Nao foi possivel gravar o marcador do patch.");
            }
        } catch (Exception e) {
            // Sem marcador o verificador pode pedir reparo e o patch e
            // reaplicado depois; nao e motivo para falhar o lancamento.
            Log.w(TAG, "Falha ao gravar marcador do patch: " + e.getMessage());
        }
    }

    private static Properties readMarker(File texdbDir) {
        File markerFile = new File(texdbDir, MARKER_NAME);
        if (!markerFile.isFile()) return null;
        Properties marker = new Properties();
        FileInputStream in = null;
        try {
            in = new FileInputStream(markerFile);
            marker.load(in);
            return marker;
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Resolve uma troca interrompida por morte do processo: se o IMG
     *  sumiu e o antigo ficou, volta o antigo; se os dois existem, a
     *  troca ja tinha terminado e o antigo e lixo. Temporario de
     *  rebuild orfao tambem e removido (a trava garante que nenhum
     *  rebuild esta rodando neste processo). */
    private static void recoverInterruptedSwap(File texdbDir, File img) {
        try {
            File old = new File(texdbDir, OLD_NAME);
            if (old.exists()) {
                if (!img.exists()) {
                    if (old.renameTo(img)) {
                        Log.w(TAG, "IMG original restaurado apos troca interrompida.");
                    }
                } else {
                    old.delete();
                }
            }
            File tmp = new File(texdbDir, TMP_NAME);
            if (tmp.exists()) tmp.delete();
        } catch (Exception e) {
            Log.w(TAG, "Recuperacao de troca interrompida falhou: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static File imgFile(File gameDir) {
        return new File(gameDir, IMG_RELATIVE_PATH);
    }

    private static MessageDigest newSha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 indisponivel", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static long readU32LE(byte[] data, int off) {
        return (data[off] & 0xFFL)
                | ((data[off + 1] & 0xFFL) << 8)
                | ((data[off + 2] & 0xFFL) << 16)
                | ((data[off + 3] & 0xFFL) << 24);
    }

    private static int readU16LE(byte[] data, int off) {
        return (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
    }

    private static void writeU32LE(byte[] data, int off, long value) {
        data[off] = (byte) value;
        data[off + 1] = (byte) (value >> 8);
        data[off + 2] = (byte) (value >> 16);
        data[off + 3] = (byte) (value >> 24);
    }

    private static void writeU16LE(byte[] data, int off, int value) {
        data[off] = (byte) value;
        data[off + 1] = (byte) (value >> 8);
    }

    private static int parseInt(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return value == null ? fallback : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
