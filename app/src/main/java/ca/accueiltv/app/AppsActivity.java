package ca.accueiltv.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Grille de toutes les applis installées. */
public class AppsActivity extends Activity {
    private static final int COLUMNS = 5;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = Ui.backdrop(this, 0xB3060B18);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_HORIZONTAL);
        list.setClipChildren(false);
        list.setPadding(Ui.dp(this, 48), Ui.dp(this, 32), Ui.dp(this, 48), Ui.dp(this, 48));

        list.addView(Ui.text(this, "Toutes les applis", 28, 0xFFFFFFFF, true),
                new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        final List<String[]> apps = loadApps();
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
                rlp.topMargin = Ui.dp(this, 24);
                list.addView(row, rlp);
            }
            FrameLayout card = Ui.appCard(this, apps.get(i)[0], apps.get(i)[1], 160, 90);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
            lp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
            row.addView(card, lp);
        }

        scroll.addView(list, new ScrollView.LayoutParams(Ui.MATCH, Ui.WRAP));
        root.addView(scroll, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        setContentView(root);
    }

    private List<String[]> loadApps() {
        PackageManager pm = getPackageManager();
        Map<String, String> byPkg = new LinkedHashMap<>();
        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : categories) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
                CharSequence label = ri.loadLabel(pm);
                byPkg.put(pkg, label == null ? pkg : label.toString());
            }
        }
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, String> e : byPkg.entrySet()) out.add(new String[]{e.getValue(), e.getKey()});
        final Collator collator = Collator.getInstance(Locale.FRENCH);
        Collections.sort(out, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return collator.compare(a[0], b[0]);
            }
        });
        return out;
    }
}
