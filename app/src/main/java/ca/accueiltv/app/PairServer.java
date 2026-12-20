package ca.accueiltv.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * Petite page web, sur le réseau local, pour taper depuis le téléphone le code
 * d'association pendant que la télé affiche la fenêtre « Associer l'appareil ».
 * Protégée par un code à 4 chiffres affiché sur la télé ; s'arrête seule après 30 minutes.
 */
final class PairServer {
    static final int PORT = 8080;
    private static PairServer current;

    static synchronized PairServer start(Context c, Cleaner.Log uiLog) throws IOException {
        if (current != null && current.running) {
            current.uiLog = uiLog;
            return current;
        }
        current = new PairServer(c.getApplicationContext(), uiLog);
        current.begin();
        return current;
    }

    static synchronized void stopAll() {
        if (current != null) current.stop();
        current = null;
    }

    final String pin;
    private final Context app;
    private volatile Cleaner.Log uiLog;
    private volatile boolean running;
    private ServerSocket server;

    private PairServer(Context app, Cleaner.Log uiLog) {
        this.app = app;
        this.uiLog = uiLog;
        this.pin = String.format(Locale.US, "%04d", new SecureRandom().nextInt(10000));
    }

    String url() {
        String ip = AdbManager.localIp();
        return "http://" + (ip == null ? "?" : ip) + ":" + PORT;
    }

    private void begin() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(PORT));
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "pair-server");
        t.setDaemon(true);
        t.start();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                stop();
            }
        }, 30L * 60L * 1000L);
    }

    private void stop() {
        running = false;
        try {
            server.close();
        } catch (Exception ignored) {
        }
        synchronized (PairServer.class) {
            if (current == this) current = null;
        }
    }

    private void loop() {
        while (running) {
            try {
                final Socket s = server.accept();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handle(s);
                    }
                }).start();
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }

    private void handle(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(20000);
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            String request = readLine(in);
            if (request == null) return;
            String[] parts = request.split(" ");
            String method = parts[0];
            String path = parts.length > 1 ? parts[1] : "/";
            int len = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                if (line.toLowerCase(Locale.US).startsWith("content-length:")) {
                    try {
                        len = Integer.parseInt(line.substring(15).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            byte[] body = new byte[Math.max(0, Math.min(len, 65536))];
            int off = 0;
            while (off < body.length) {
                int n = in.read(body, off, body.length - off);
                if (n < 0) break;
                off += n;
            }
            Map<String, String> form = parseForm(new String(body, 0, off, "UTF-8"));

            String html;
            if (!"POST".equals(method)) {
                html = page("", null);
            } else if (!pin.equals(trim(form.get("pin")))) {
                html = page(note("Code de sécurité incorrect : c'est le code à 4 chiffres affiché sur l'écran "
                        + "Confidentialité de la télé.", false), null);
            } else if (path.startsWith("/pair")) {
                html = doPair(form);
            } else if (path.startsWith("/clean")) {
                html = doAction("clean", null);
            } else if (path.startsWith("/list")) {
                html = doList();
            } else if (path.startsWith("/disable")) {
                html = doAction("disable", form.get("pkgs"));
            } else if (path.startsWith("/finish")) {
                html = doAction("finish", null);
            } else {
                html = page("", pin);
            }

            byte[] out = html.getBytes("UTF-8");
            OutputStream os = s.getOutputStream();
            os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n"
                    + "Content-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            os.write(out);
            os.flush();
        } catch (Exception ignored) {
        }
    }

    private String doPair(Map<String, String> form) {
        String portText = trim(form.get("port"));
        // On accepte « 37415 » ou « 192.168.1.20:37415 »
        if (portText.contains(":")) portText = portText.substring(portText.lastIndexOf(':') + 1);
        portText = portText.replaceAll("[^0-9]", "");
        final String code = trim(form.get("code")).replaceAll("[^0-9]", "");
        if (portText.isEmpty() || code.length() != 6) {
            return page(note("Il faut le port (les chiffres après les deux-points) et le code à 6 chiffres.", false), pin);
        }
        final int port = Integer.parseInt(portText);
        try {
            Cleaner.EXEC.submit(new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    AdbManager.get(app).pairWith(port, code);
                    return null;
                }
            }).get(60, TimeUnit.SECONDS);
            Cleaner.markPaired(app);
            log("Association réussie ✓ (depuis le téléphone)");
            return page(note("Association réussie ! Sur la télé, appuie sur Retour pour fermer la fenêtre "
                    + "d'association (laisse le débogage sans fil activé), puis appuie ici sur « Nettoyer maintenant ».", true), pin);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log("Échec de l'association : " + cause.getMessage());
            return page(note("Échec de l'association (" + esc(String.valueOf(cause.getMessage()))
                    + "). Le port et le code changent à chaque ouverture de la fenêtre : vérifie-les et réessaie.", false), pin);
        }
    }

    private String doAction(final String what, final String pkgs) {
        final StringBuilder sb = new StringBuilder();
        final Cleaner.Log both = new Cleaner.Log() {
            @Override
            public void line(String s) {
                sb.append(s).append('\n');
                log(s);
            }
        };
        try {
            Cleaner.EXEC.submit(new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    if ("clean".equals(what)) Cleaner.clean(app, both);
                    else if ("finish".equals(what)) Cleaner.finish(app, both);
                    else if ("disable".equals(what)) {
                        List<String> list = new ArrayList<>(Arrays.asList((pkgs == null ? "" : pkgs).split("[\\s,;]+")));
                        Cleaner.disableList(app, list, both);
                    }
                    return null;
                }
            }).get(180, TimeUnit.SECONDS);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            both.line("Erreur : " + cause.getMessage());
        }
        return page("<pre>" + esc(sb.toString()) + "</pre>", "finish".equals(what) ? null : pin);
    }

    private String doList() {
        final List<String> all = new ArrayList<>();
        final StringBuilder errors = new StringBuilder();
        try {
            all.addAll(Cleaner.EXEC.submit(new Callable<List<String>>() {
                @Override
                public List<String> call() throws Exception {
                    return Cleaner.listPackages(app, new Cleaner.Log() {
                        @Override
                        public void line(String s) {
                            log(s);
                        }
                    });
                }
            }).get(60, TimeUnit.SECONDS));
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            errors.append(cause.getMessage());
        }
        if (errors.length() > 0) return page(note("Erreur : " + esc(errors.toString()), false), pin);
        List<String> suspects = Cleaner.suspects(all);
        StringBuilder sb = new StringBuilder();
        sb.append("<h2>Applis installées (").append(all.size()).append(")</h2>");
        if (!suspects.isEmpty()) {
            sb.append("<p>Noms qui ressemblent à du pistage (à vérifier, rien n'a été touché) :</p><pre class='warn'>");
            for (String p : suspects) sb.append(esc(p)).append('\n');
            sb.append("</pre>");
        }
        sb.append("<p>Liste complète (tu peux la copier et l'envoyer à Claude) :</p><pre>");
        for (String p : all) sb.append(esc(p)).append('\n');
        sb.append("</pre>");
        return page(sb.toString(), pin);
    }

    private void log(String s) {
        Cleaner.Log l = uiLog;
        if (l != null) l.line(s);
    }

    // ---------- HTML ----------

    private String page(String message, String knownPin) {
        boolean paired = Cleaner.isPaired(app);
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang='fr'><head><meta charset='utf-8'>")
                .append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<title>Accueil Nature</title><style>")
                .append("body{font-family:system-ui,sans-serif;background:#0d1730;color:#f2f4fa;margin:0;padding:18px;line-height:1.45}")
                .append("h1{font-size:22px;margin:4px 0 14px}h2{font-size:18px;margin:22px 0 8px}")
                .append(".card{background:#18244a;border-radius:14px;padding:16px;margin:14px 0}")
                .append("label{display:block;font-size:14px;margin:10px 0 4px;color:#c8d0e8}")
                .append("input,textarea{width:100%;box-sizing:border-box;font-size:20px;padding:10px;border-radius:10px;border:1px solid #3a4a80;background:#0d1730;color:#fff}")
                .append("button{width:100%;margin-top:14px;font-size:18px;padding:13px;border:0;border-radius:12px;background:#f2b880;color:#1a1320;font-weight:700}")
                .append("button.alt{background:#3a4a80;color:#fff}")
                .append("pre{white-space:pre-wrap;word-break:break-all;background:#0a1124;padding:12px;border-radius:10px;font-size:13px}")
                .append("pre.warn{border:1px solid #f2b880}.ok{color:#9be3a4}.bad{color:#ff9b9b}small{color:#aab4d4}")
                .append("</style></head><body><h1>Accueil Nature · Confidentialité</h1>");
        if (!message.isEmpty()) h.append("<div class='card'>").append(message).append("</div>");

        String pinField = knownPin != null
                ? "<input type='hidden' name='pin' value='" + esc(knownPin) + "'>"
                : "<label>Code de sécurité (4 chiffres, affiché sur la télé)</label>"
                + "<input name='pin' inputmode='numeric' maxlength='4' required>";

        h.append("<div class='card'><h2>1. Associer (une seule fois)</h2>")
                .append("<small>Sur la télé : Options pour les développeurs › Débogage sans fil › « Associer l'appareil avec un code d'association ». Laisse la fenêtre ouverte et recopie ici ce qu'elle affiche.</small>")
                .append("<form method='post' action='/pair'>").append(pinField)
                .append("<label>Port (les chiffres après les deux-points, ex. 37415)</label><input name='port' inputmode='numeric' required>")
                .append("<label>Code d'association (6 chiffres)</label><input name='code' inputmode='numeric' maxlength='6' required>")
                .append("<button>Associer</button></form>")
                .append(paired ? "<p class='ok'>Association déjà faite ✓</p>" : "")
                .append("</div>");

        h.append("<div class='card'><h2>2. Nettoyer</h2>")
                .append("<small>Désactive les applis de pistage connues, active le DNS anti-pistage AdGuard, coupe les recherches Wi-Fi/Bluetooth en arrière-plan et met Accueil Nature comme écran d'accueil.</small>")
                .append("<form method='post' action='/clean'>").append(pinField).append("<button>Nettoyer maintenant</button></form>")
                .append("<form method='post' action='/list'>").append(pinField).append("<button class='alt'>Voir les applis installées</button></form>")
                .append("</div>");

        h.append("<div class='card'><h2>Désactiver d'autres applis</h2>")
                .append("<small>Un nom de paquet par ligne (par exemple ceux que Claude t'indique). Les applis indispensables sont protégées.</small>")
                .append("<form method='post' action='/disable'>").append(pinField)
                .append("<textarea name='pkgs' rows='4' placeholder='com.exemple.analytics'></textarea>")
                .append("<button class='alt'>Désactiver</button></form></div>");

        h.append("<div class='card'><h2>3. Terminer</h2>")
                .append("<small>Coupe le débogage sans fil et cette page. À faire quand tu as fini.</small>")
                .append("<form method='post' action='/finish'>").append(pinField).append("<button class='alt'>Terminer</button></form></div>");

        h.append("</body></html>");
        return h.toString();
    }

    private static String note(String text, boolean ok) {
        return "<p class='" + (ok ? "ok" : "bad") + "'>" + text + "</p>";
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') bo.write(b);
            if (bo.size() > 8192) break;
        }
        if (b == -1 && bo.size() == 0) return null;
        return bo.toString("ISO-8859-1");
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> m = new HashMap<>();
        if (body == null || body.isEmpty()) return m;
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            try {
                String k = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), "UTF-8");
                String v = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                m.put(k, v);
            } catch (Exception ignored) {
            }
        }
        return m;
    }
}
