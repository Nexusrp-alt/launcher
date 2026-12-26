package com.glory.launcher.util;

import java.util.Locale;

/**
 * Utilidades de formatação de números para o launcher Nexus RP (pt-BR).
 *
 * Antes esta classe convertia dígitos ocidentais (0-9) para dígitos persas
 * e usava unidades em persa. Agora devolve dígitos ocidentais normais
 * e unidades em português, sem nenhuma formatação RTL.
 * O nome da classe e dos métodos foi mantido para não quebrar as chamadas
 * existentes em DataDownloadActivity, ForceUpdateActivity e
 * DataDownloadService.
 */
public class PersianUtils {

    /** Mantido por compatibilidade: agora devolve o texto como está (dígitos ocidentais). */
    public static String toPersianDigits(int number) {
        return String.valueOf(number);
    }

    public static String toPersianDigits(long number) {
        return String.valueOf(number);
    }

    public static String toPersianDigits(String text) {
        if (text == null) return "";
        return text;
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 bytes";
        final String[] units = new String[]{"byte", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024));
        if (digitGroups >= units.length) digitGroups = units.length - 1;
        double value = bytes / Math.pow(1024, digitGroups);
        String formatted = String.format(new Locale("pt", "BR"), digitGroups == 0 ? "%.0f" : "%.1f", value);
        return formatted + " " + units[digitGroups];
    }

    public static String formatSpeed(double bytesPerSec) {
        if (bytesPerSec <= 0) return "0 KB/s";
        double kb = bytesPerSec / 1024.0;
        if (kb < 1024.0) {
            String val = String.format(new Locale("pt", "BR"), "%.1f", kb);
            return val + " KB/s";
        }
        double mb = kb / 1024.0;
        String val = String.format(new Locale("pt", "BR"), "%.1f", mb);
        return val + " MB/s";
    }

    public static String formatDuration(long seconds) {
        if (seconds < 0) seconds = 0;
        long mins = seconds / 60;
        long secs = seconds % 60;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }
}
