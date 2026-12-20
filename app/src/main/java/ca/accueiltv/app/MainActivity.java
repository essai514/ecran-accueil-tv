package ca.accueiltv.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/** L'écran d'accueil : fond nature, horloge, applis favorites et raccourcis. */
public class MainActivity extends Activity {
    private LinearLayout favRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = Ui.backdrop(this, 0);

        // Horloge et date en haut à gauche
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Ui.dp(this, 48), Ui.dp(this, 28), 0, 0);
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        styleClock(clock, 54, true);
        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE d MMMM");
        date.setFormat12Hour("EEEE d MMMM");
        styleClock(date, 20, false);
        top.addView(clock);
        top.addView(date);
        root.addView(top, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.START));

        // Applis favorites et raccourcis en bas
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(0, 0, 0, Ui.dp(this, 34));
        bottom.setClipChildren(false);
        bottom.setClipToPadding(false);

        favRow = new LinearLayout(this);
        favRow.setOrientation(LinearLayout.HORIZONTAL);
        favRow.setGravity(Gravity.CENTER);
        favRow.setClipChildren(false);
        favRow.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        bottom.addView(favRow, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setClipChildren(false);
        addAction(actions, "Toutes les applis", new Intent(this, AppsActivity.class));
        addAction(actions, "Paramètres", new Intent(Settings.ACTION_SETTINGS));
        addAction(actions, "Confidentialité", new Intent(this, CleanActivity.class));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        alp.topMargin = Ui.dp(this, 14);
        bottom.addView(actions, alp);

        root.addView(bottom, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        setContentView(root);
    }

    private void styleClock(TextClock t, float sp, boolean bold) {
        t.setTextSize(sp);
        t.setTextColor(0xFFFFFFFF);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setShadowLayer(10f, 0f, 3f, 0xAA000000);
    }

    private void addAction(LinearLayout row, String label, final Intent intent) {
        TextView b = Ui.pill(this, label);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(intent);
                } catch (Exception ignored) {
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        lp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        row.addView(b, lp);
    }

    @Override
    protected void onResume() {
        super.onResume();
        View focused = getCurrentFocus();
        int focusIndex = -1;
        if (focused == null) focusIndex = 0;
        else if (focused.getParent() == favRow) focusIndex = favRow.indexOfChild(focused);

        // On reconstruit les vignettes : une appli a pu être installée entre-temps
        favRow.removeAllViews();
        for (String[] f : Ui.FAVORIS) {
            FrameLayout card = Ui.appCard(this, f[0], f[1], 150, 84);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.setMargins(Ui.dp(this, 11), 0, Ui.dp(this, 11), 0);
            favRow.addView(card, lp);
        }
        if (focusIndex >= 0 && focusIndex < favRow.getChildCount()) {
            favRow.getChildAt(focusIndex).requestFocus();
        }
    }

    @Override
    public void onBackPressed() {
        // C'est l'écran d'accueil : le bouton Retour ne fait rien ici.
    }
}
