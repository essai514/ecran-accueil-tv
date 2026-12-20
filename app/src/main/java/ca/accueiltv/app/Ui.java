package ca.accueiltv.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Petits outils d'interface partagés par les écrans. */
final class Ui {
    private Ui() {
    }

    /** Applis mises en avant sur l'écran d'accueil, dans l'ordre. */
    static final String[][] FAVORIS = {
            {"Netflix", "com.netflix.ninja"},
            {"YouTube", "com.google.android.youtube.tv"},
            {"Prime Video", "com.amazon.amazonvideo.livingroom"},
            {"Disney+", "com.disney.disneyplus"},
            {"Crave", "ca.bellmedia.cravetv"},
    };

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable border(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, 3), Color.WHITE);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setShadowLayer(6f, 0f, 2f, 0x99000000);
        return t;
    }

    /** Bouton arrondi qui devient blanc quand il a le focus de la télécommande. */
    static TextView pill(final Context c, String s) {
        final TextView t = text(c, s, 16, Color.WHITE, true);
        t.setPadding(dp(c, 22), dp(c, 10), dp(c, 22), dp(c, 10));
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(rounded(c, 0x80101828, 24));
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean has) {
                t.setBackground(rounded(c, has ? 0xF2FFFFFF : 0x80101828, 24));
                t.setTextColor(has ? 0xFF101828 : Color.WHITE);
                if (has) t.setShadowLayer(0f, 0f, 0f, 0);
                else t.setShadowLayer(6f, 0f, 2f, 0x99000000);
                v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(120).start();
            }
        });
        return t;
    }

    static void focusZoom(View v, final float radiusDp) {
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean has) {
                view.animate().scaleX(has ? 1.12f : 1f).scaleY(has ? 1.12f : 1f).setDuration(140).start();
                view.setElevation(has ? dp(view.getContext(), 12) : 0);
                if (Build.VERSION.SDK_INT >= 23 && view instanceof FrameLayout) {
                    ((FrameLayout) view).setForeground(has ? border(view.getContext(), radiusDp) : null);
                }
            }
        });
    }

    static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static Intent launchIntent(PackageManager pm, String pkg) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    static Drawable bannerFor(PackageManager pm, String pkg) {
        try {
            Drawable d = pm.getApplicationBanner(pkg);
            if (d != null) return d;
        } catch (Exception ignored) {
        }
        Intent i = launchIntent(pm, pkg);
        if (i != null) {
            try {
                Drawable d = pm.getActivityBanner(i);
                if (d != null) return d;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    static void open(Activity a, String pkg) {
        Intent i = launchIntent(a.getPackageManager(), pkg);
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                a.startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        openStore(a, pkg);
    }

    static void openStore(Activity a, String pkg) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=" + pkg))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                Toast.makeText(a, "Impossible d'ouvrir le Play Store", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Vignette d'appli : bannière TV si l'appli en a une, sinon icône et nom. */
    static FrameLayout appCard(final Activity a, String label, final String pkg, int wDp, int hDp) {
        PackageManager pm = a.getPackageManager();
        final boolean installed = isInstalled(pm, pkg);
        FrameLayout card = new FrameLayout(a);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(rounded(a, 0xE6182030, 10));
        card.setClipToOutline(true);
        card.setContentDescription(label);

        Drawable banner = installed ? bannerFor(pm, pkg) : null;
        if (banner != null) {
            ImageView iv = new ImageView(a);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageDrawable(banner);
            card.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        } else {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            if (installed) {
                try {
                    ImageView ic = new ImageView(a);
                    ic.setImageDrawable(pm.getApplicationIcon(pkg));
                    col.addView(ic, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));
                } catch (Exception ignored) {
                }
            }
            TextView t = text(a, label, 16, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            col.addView(t);
            if (!installed) {
                TextView sub = text(a, "Installer", 12, 0xFFB0C4DE, false);
                sub.setGravity(Gravity.CENTER);
                col.addView(sub);
            }
            card.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));
        }

        focusZoom(card, 10);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (installed) open(a, pkg);
                else openStore(a, pkg);
            }
        });
        card.setLayoutParams(new LinearLayout.LayoutParams(dp(a, wDp), dp(a, hDp)));
        return card;
    }

    /** Fond d'écran nature avec un voile sombre optionnel. */
    static FrameLayout backdrop(Activity a, int veilColor) {
        FrameLayout root = new FrameLayout(a);
        ImageView bg = new ImageView(a);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bg.setImageResource(R.drawable.wallpaper);
        root.addView(bg, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (veilColor != 0) {
            View veil = new View(a);
            veil.setBackgroundColor(veilColor);
            root.addView(veil, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        return root;
    }
}
