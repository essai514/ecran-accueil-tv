package ca.accueiltv.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Actions de confidentialité, exécutées par ADB sur la clé.
 * Tout ce qui est désactivé est noté pour pouvoir être restauré.
 */
final class Cleaner {
    private Cleaner() {
    }

    interface Log {
        void line(String s);
    }

    /** Toutes les actions ADB passent par ce fil unique, l'une après l'autre. */
    static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    /** Applis de pistage et de rapports, désactivées si elles sont présentes. */
    static final String[] TRACKERS = {
            "com.google.android.feedback",
            "com.google.android.tvrecommendations",
            "com.google.android.leanbacklauncher.recommendations",
            "com.google.android.tv.bugreportsender",
    };

    /** Écrans d'accueil de Google (désactivation optionnelle). */
    static final String[] GOOGLE_HOMES = {
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
    };

    /** Serveur DNS qui bloque le pistage et les pubs (AdGuard, gratuit, sans compte). */
    static final String DNS = "dns.adguard-dns.com";

    /** Noms qui ressemblent à du pistage : affichés pour vérification, jamais touchés automatiquement. */
    private static final Pattern SUSPECT = Pattern.compile(
            "(?i)(analytic|statist|telemetr|tracker|tracking|report|logger|crash|diagnos|feedback|advert|adservice"
                    + "|(^|\\.)ads($|\\.)|(^|\\.)f?ota($|\\.)|otaupdate|otaservice|upgrade)");

    private static final Pattern PKG_NAME = Pattern.compile("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$");

    /** Paquets indispensables qu'on refuse de désactiver. */
    private static final Set<String> NEVER = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.settings", "com.android.tv.settings",
            "com.google.android.gms", "com.google.android.gsf", "com.android.vending",
            "com.android.providers.settings", "com.android.shell", "com.android.packageinstaller",
            "com.google.android.packageinstaller", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.android.networkstack",
            "com.google.android.networkstack", "com.google.android.webview", "com.android.webview",
            "com.android.phone", "com.android.bluetooth", "com.android.inputmethod.latin",
            "com.google.android.leanback.ime", "com.google.android.tv.remote.service",
            "com.google.android.katniss", "com.google.android.apps.mediashell"));

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("accueil", Context.MODE_PRIVATE);
    }

    static boolean isPaired(Context c) {
        return prefs(c).getBoolean("paired", false);
    }

    static void markPaired(Context c) {
        prefs(c).edit().putBoolean("paired", true).apply();
    }

    private static AdbManager connect(Context c, Log log) throws Exception {
        AdbManager m = AdbManager.get(c);
        if (!m.isConnected()) {
            log.line("Connexion au débogage…");
            m.ensureConnected(c);
            log.line("Connecté ✓");
        }
        return m;
    }

    /** Liste des paquets (option "-d" : seulement ceux désactivés). */
    private static Set<String> packages(AdbManager m, String option) throws Exception {
        Set<String> out = new LinkedHashSet<>();
        for (String line : m.exec("pm list packages " + option).split("\n")) {
            line = line.trim();
            if (line.startsWith("package:")) out.add(line.substring(8).trim());
        }
        return out;
    }

    private static void remember(Context c, String pkg) {
        Set<String> done = new HashSet<>(prefs(c).getStringSet("disabled", new HashSet<String>()));
        done.add(pkg);
        prefs(c).edit().putStringSet("disabled", done).apply();
    }

    private static boolean disableOne(Context c, AdbManager m, String pkg, Log log) throws Exception {
        String out = m.exec("pm disable-user --user 0 " + pkg);
        boolean ok = out.toLowerCase(Locale.US).contains("disabled");
        log.line(pkg + " → " + (ok ? "désactivé ✓" : out));
        if (ok) remember(c, pkg);
        return ok;
    }

    /** Nettoyage complet : applis de pistage, DNS anti-pistage, recherches réseau, écran d'accueil. */
    static void clean(Context c, Log log) throws Exception {
        AdbManager m = connect(c, log);
        Set<String> installed = packages(m, "");
        Set<String> disabled = packages(m, "-d");

        log.line("Applis de pistage :");
        int count = 0;
        for (String pkg : TRACKERS) {
            if (!installed.contains(pkg)) continue;
            if (disabled.contains(pkg)) {
                log.line(pkg + " → déjà désactivé");
                continue;
            }
            if (disableOne(c, m, pkg, log)) count++;
        }
        if (count == 0) log.line("(rien de nouveau à désactiver)");

        log.line("DNS anti-pistage…");
        m.exec("settings put global private_dns_mode hostname");
        m.exec("settings put global private_dns_specifier " + DNS);
        log.line("DNS privé : " + m.exec("settings get global private_dns_specifier") + " ✓");

        m.exec("settings put global wifi_scan_always_enabled 0");
        m.exec("settings put global ble_scan_always_enabled 0");
        log.line("Recherches Wi-Fi et Bluetooth en arrière-plan coupées ✓");

        setHome(c, m, log);

        List<String> suspects = suspects(installed);
        if (!suspects.isEmpty()) {
            log.line("À vérifier (non touchés) : " + join(suspects));
        }
        log.line("Nettoyage terminé ✓  Quand tu as fini, appuie sur « Terminer ».");
    }

    static void setHomeOnly(Context c, Log log) throws Exception {
        setHome(c, connect(c, log), log);
    }

    private static void setHome(Context c, AdbManager m, Log log) throws Exception {
        String comp = c.getPackageName() + "/" + MainActivity.class.getName();
        String out = m.exec("cmd package set-home-activity --user 0 " + comp);
        boolean ok = out.isEmpty() || out.toLowerCase(Locale.US).contains("success");
        log.line("Écran d'accueil par défaut : " + (ok ? "Accueil Nature ✓" : out));
    }

    /** Optionnel : désactive l'accueil Google pour que le bouton Accueil arrive toujours ici. */
    static void disableGoogleHome(Context c, Log log) throws Exception {
        AdbManager m = connect(c, log);
        setHome(c, m, log);
        Set<String> installed = packages(m, "");
        Set<String> disabled = packages(m, "-d");
        boolean any = false;
        for (String pkg : GOOGLE_HOMES) {
            if (!installed.contains(pkg) || disabled.contains(pkg)) continue;
            any = true;
            disableOne(c, m, pkg, log);
        }
        if (!any) log.line("Aucun accueil Google actif trouvé.");
        log.line("Appuie sur le bouton Accueil de la télécommande pour vérifier.");
    }

    /** Désactive une liste de paquets choisie par l'utilisateur (depuis le téléphone). */
    static void disableList(Context c, List<String> pkgs, Log log) throws Exception {
        AdbManager m = connect(c, log);
        Set<String> installed = packages(m, "");
        for (String raw : pkgs) {
            String pkg = raw.trim();
            if (pkg.isEmpty()) continue;
            if (!PKG_NAME.matcher(pkg).matches()) {
                log.line(pkg + " → nom invalide, ignoré");
            } else if (NEVER.contains(pkg) || pkg.equals(c.getPackageName()) || isFavorite(pkg)) {
                log.line(pkg + " → indispensable, ignoré");
            } else if (!installed.contains(pkg)) {
                log.line(pkg + " → pas installé");
            } else {
                disableOne(c, m, pkg, log);
            }
        }
    }

    /** Remet tout comme avant. */
    static void restore(Context c, Log log) throws Exception {
        AdbManager m = connect(c, log);
        Set<String> toEnable = new LinkedHashSet<>(prefs(c).getStringSet("disabled", new HashSet<String>()));
        toEnable.addAll(Arrays.asList(TRACKERS));
        toEnable.addAll(Arrays.asList(GOOGLE_HOMES));
        Set<String> disabled = packages(m, "-d");
        for (String pkg : toEnable) {
            if (!disabled.contains(pkg)) continue;
            String out = m.exec("pm enable " + pkg);
            log.line(pkg + " → " + (out.toLowerCase(Locale.US).contains("enabled") ? "réactivé ✓" : out));
        }
        m.exec("settings put global private_dns_mode opportunistic");
        m.exec("settings delete global private_dns_specifier");
        log.line("DNS remis par défaut ✓");
        prefs(c).edit().remove("disabled").apply();
        log.line("Restauration terminée. Pour revenir à l'accueil Google, appuie sur Accueil et choisis-le si on te le propose.");
    }

    /** Coupe le débogage sans fil (plus sûr quand on a fini). */
    static void finish(Context c, Log log) throws Exception {
        PairServer.stopAll();
        try {
            AdbManager m = connect(c, log);
            m.exec("settings put global adb_wifi_enabled 0");
        } catch (Exception ignored) {
            // La connexion se coupe d'elle-même quand le débogage s'arrête.
        }
        try {
            AdbManager.get(c).disconnectQuietly();
        } catch (Exception ignored) {
        }
        log.line("Débogage sans fil coupé ✓  Pour refaire une action plus tard, réactive-le dans les options pour les développeurs.");
    }

    /** Liste triée de tous les paquets, pour la page du téléphone. */
    static List<String> listPackages(Context c, Log log) throws Exception {
        List<String> out = new ArrayList<>(packages(connect(c, log), ""));
        Collections.sort(out);
        return out;
    }

    static List<String> suspects(Iterable<String> pkgs) {
        List<String> out = new ArrayList<>();
        for (String p : pkgs) {
            if (NEVER.contains(p) || isFavorite(p)) continue;
            if (SUSPECT.matcher(p).find()) out.add(p);
        }
        Collections.sort(out);
        return out;
    }

    private static boolean isFavorite(String pkg) {
        for (String[] f : Ui.FAVORIS) if (f[1].equals(pkg)) return true;
        return false;
    }

    static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(s);
        }
        return sb.toString();
    }
}
