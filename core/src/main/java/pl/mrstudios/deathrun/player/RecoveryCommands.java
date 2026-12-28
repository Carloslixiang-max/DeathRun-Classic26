package pl.mrstudios.deathrun.player;

import java.util.Locale;

public final class RecoveryCommands {
    private RecoveryCommands() {}
    public static boolean allowed(String command) {
        String[] parts = command.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length != 2) return false;
        String name = parts[0];
        if (name.startsWith("/")) name = name.substring(1);
        if (name.startsWith("deathrun:")) name = name.substring("deathrun:".length());
        return (name.equals("dr") || name.equals("deathrun"))
                && (parts[1].equals("recover") || parts[1].equals("leave"));
    }
    public static boolean hubReturn(String command) {
        String text = command.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        return java.util.Set.of("/hub", "/sj hub", "/sj leave").contains(text);
    }

    public static boolean participant(String command) {
        if (allowed(command) || hubReturn(command)) return true;
        String[] parts = command.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length < 2) return false;
        String name = parts[0].replaceFirst("^/", "").replaceFirst("^deathrun:", "");
        if (!name.equals("dr") && !name.equals("deathrun")) return false;
        if (parts.length == 2 && parts[1].equals("source")) return true;
        return parts.length == 3 && parts[1].equals("join")
                && (parts[2].equals("leave") || parts[2].equals("lobby"));
    }
    public static boolean allowedWhileQueued(String command) {
        if (participant(command)) return true;
        String[] parts = command.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length < 2) return false;
        String name = parts[0].replaceFirst("^/", "").replaceFirst("^deathrun:", "");
        if (!name.equals("dr") && !name.equals("deathrun")) return false;
        return (parts.length == 2 && (parts[1].equals("maps") || parts[1].equals("vote")))
                || (parts.length == 3 && parts[1].equals("vote") && parts[2].equals("leave"))
                || (parts.length == 3 && parts[1].equals("join") && parts[2].matches("[a-z0-9_.-]{1,80}"));
    }
}
