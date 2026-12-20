package ca.accueiltv.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Écran « Confidentialité » : association, nettoyage, accueil par défaut, restauration. */
public class CleanActivity extends Activity {
    private TextView info;
    private TextView logView;
    private ScrollView logScroll;

    interface Action {
        void run(Context c, Cleaner.Log log) throws Exception;
    }

    private final Cleaner.Log log = new Cleaner.Log() {
        @Override
        public void line(final String s) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (logView == null) return;
                    logView.append(s + "\n");
                    logScroll.post(new Runnable() {
                        @Override
                        public void run() {
                            logScroll.fullScroll(View.FOCUS_DOWN);
                        }
                    });
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = Ui.backdrop(this, 0xC0060B18);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding(Ui.dp(this, 48), Ui.dp(this, 32), Ui.dp(this, 48), Ui.dp(this, 32));
        content.setClipChildren(false);

        // Colonne de gauche : boutons
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClipChildren(false);
        left.setClipToPadding(false);
        left.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        left.addView(Ui.text(this, "Confidentialité", 28, 0xFFFFFFFF, true));
        left.addView(Ui.text(this, "Anti-pistage et écran d'accueil", 15, 0xFFC8D0E8, false));

        TextView first = addButton(left, "1. Associer (une seule fois)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startPairing();
            }
        });
        addButton(left, "2. Nettoyer la télémétrie", runner(new Action() {
            @Override
            public void run(Context c, Cleaner.Log l) throws Exception {
                Cleaner.clean(c, l);
            }
        }));
        addButton(left, "Mettre cet accueil par défaut", runner(new Action() {
            @Override
            public void run(Context c, Cleaner.Log l) throws Exception {
                Cleaner.setHomeOnly(c, l);
            }
        }));
        addButton(left, "Désactiver l'accueil Google", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmGoogleHome();
            }
        });
        addButton(left, "Tout restaurer", runner(new Action() {
            @Override
            public void run(Context c, Cleaner.Log l) throws Exception {
                Cleaner.restore(c, l);
            }
        }));
        addButton(left, "Terminer (couper le débogage)", runner(new Action() {
            @Override
            public void run(Context c, Cleaner.Log l) throws Exception {
                Cleaner.finish(c, l);
            }
        }));
        content.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 380), Ui.MATCH));

        // Colonne de droite : explications et journal
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        info = Ui.text(this, "", 16, 0xFFFFFFFF, false);
        info.setLineSpacing(0f, 1.15f);
        right.addView(info, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        logScroll = new ScrollView(this);
        logScroll.setFocusable(false);
        logScroll.setBackground(Ui.rounded(this, 0xCC0A1124, 12));
        logScroll.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        logView = Ui.text(this, "", 14, 0xFFE0E6F4, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setShadowLayer(0f, 0f, 0f, 0);
        logScroll.addView(logView);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f);
        llp.topMargin = Ui.dp(this, 14);
        right.addView(logScroll, llp);
        content.addView(right, new LinearLayout.LayoutParams(0, Ui.MATCH, 1f));

        root.addView(content, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        setContentView(root);
        first.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        showDefaultInfo();
    }

    private void showDefaultInfo() {
        boolean paired = Cleaner.isPaired(this);
        info.setText((paired ? "Association : faite ✓\n" : "Association : pas encore faite\n")
                + "Avant de commencer : Paramètres › Système › À propos › clique 7 fois sur « Version de l'OS » "
                + "pour activer les options pour les développeurs.\n"
                + (paired ? "Vérifie que « Débogage sans fil » est activé, puis appuie sur « 2. Nettoyer »."
                : "Appuie ensuite sur « 1. Associer » et suis les étapes."));
    }

    private TextView addButton(LinearLayout parent, String label, View.OnClickListener l) {
        TextView b = Ui.pill(this, label);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        lp.topMargin = Ui.dp(this, 12);
        parent.addView(b, lp);
        return b;
    }

    private View.OnClickListener runner(final Action a) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                log.line("—");
                final Context app = getApplicationContext();
                Cleaner.EXEC.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            a.run(app, log);
                        } catch (Exception e) {
                            log.line("Erreur : " + e.getMessage());
                        }
                    }
                });
            }
        };
    }

    private void startPairing() {
        try {
            PairServer s = PairServer.start(this, log);
            String text = "ÉTAPE A — Sur ton téléphone (même Wi-Fi), ouvre :\n"
                    + "      " + s.url() + "\n"
                    + "      Code de sécurité : " + s.pin + "\n\n"
                    + "ÉTAPE B — Sur la télé : Paramètres › Système › Options pour les développeurs › "
                    + "Débogage sans fil → active-le → « Associer l'appareil avec un code d'association ». "
                    + "Laisse cette fenêtre ouverte.\n\n"
                    + "ÉTAPE C — Sur le téléphone, entre le port (les chiffres après « : ») et le code à 6 chiffres "
                    + "affichés sur la télé, puis appuie sur « Associer ».\n\n"
                    + "Pas de « Débogage sans fil » ? Active « Débogage USB » ou « Débogage réseau », puis appuie "
                    + "directement sur « 2. Nettoyer » et accepte la fenêtre « Autoriser le débogage ».";
            info.setText(text);
            log.line("Page d'association : " + s.url() + "  (code " + s.pin + ")");
        } catch (Exception e) {
            log.line("Impossible de démarrer la page d'association : " + e.getMessage());
        }
    }

    private void confirmGoogleHome() {
        new AlertDialog.Builder(this)
                .setTitle("Désactiver l'accueil Google ?")
                .setMessage("Le bouton Accueil ouvrira toujours Accueil Nature. "
                        + "Tu pourras tout remettre avec « Tout restaurer ».")
                .setPositiveButton("Désactiver", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        runner(new Action() {
                            @Override
                            public void run(Context c, Cleaner.Log l) throws Exception {
                                Cleaner.disableGoogleHome(c, l);
                            }
                        }).onClick(null);
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }
}
