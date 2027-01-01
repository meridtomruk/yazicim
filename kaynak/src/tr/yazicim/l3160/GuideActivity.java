package tr.yazicim.l3160;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Kullanım kılavuzu: nasıl yapılır, sorun çözme, İngilizce terimler sözlüğü. */
public class GuideActivity extends Activity {
    private static final Locale TR = new Locale("tr");
    private int tab; private String find = ""; private LinearLayout out; private Ui.Flow tabs; private EditText box;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        tab = b != null ? b.getInt("sekme") : getIntent().getIntExtra("sekme", 0);
        LinearLayout p = Ui.page(this, "Kullanım kılavuzu", null);
        LinearLayout s = Ui.row(this);
        s.setBackground(Ui.shape(getColor(R.color.card), Ui.dp(this, 16))); s.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 12), 0);
        s.addView(Ui.icon(this, R.drawable.ic_search, R.color.muted, 22));
        box = new EditText(this);
        box.setBackground(null); box.setSingleLine(); box.setHint("Konu ya da terim arayın"); box.setTextSize(16);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.setTextColor(getColor(R.color.ink)); box.setHintTextColor(getColor(R.color.muted));
        box.setMinHeight(Ui.dp(this, 52));
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int n, int k) { }
            @Override public void onTextChanged(CharSequence c, int a, int n, int k) { }
            @Override public void afterTextChanged(Editable e) { String f = e.toString().trim(); if (!f.equals(find)) { find = f; fill(); } }
        });
        s.addView(box, Ui.lp(0, -2, 1, Ui.dp(this, 10), 0, 0, 0));
        p.addView(s);
        tabs = Ui.chips(this, new String[]{"Nasıl yapılır", "Sorun çözme", "Sözlük"}, tab, i -> { tab = i; fill(); });
        p.addView(tabs, Ui.fill(this, 12));
        out = Ui.col(this);
        p.addView(out, Ui.fill(this, 14));
        fill();
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("sekme", tab); }

    private void fill() {
        out.removeAllViews();
        boolean f = !find.isEmpty();
        tabs.setVisibility(f ? View.GONE : View.VISIBLE);
        if (!f) { section(null, tab == 0 ? Help.HOW : tab == 1 ? Help.FIX : Help.WORDS, tab == 2); return; }
        section("Sözlük", Help.WORDS, true); section("Nasıl yapılır", Help.HOW, false); section("Sorun çözme", Help.FIX, false);
        if (out.getChildCount() == 0) out.addView(Ui.text(this, "\"" + find + "\" bulunamadı. Daha kısa bir sözcük deneyin.", 15, R.color.muted, false));
    }
    /** "ınk" ile "ink", "I" ile "i" aynı sayılsın. */
    private static String flat(String s) { return s.toLowerCase(TR).replace('ı', 'i').replace("i̇", "i"); }
    private void section(String title, String[][] all, boolean words) {
        java.util.List<View> v = new java.util.ArrayList<>();
        String q = flat(find);
        for (String[] e : all) if (q.isEmpty() || flat(e[0] + " " + e[1] + " " + e[2]).contains(q)) v.add(words ? word(e) : topic(e));
        if (v.isEmpty()) return;
        if (title != null) out.addView(Ui.text(this, title, 17, R.color.ink, true), Ui.fill(this, out.getChildCount() == 0 ? 0 : 22));
        LinearLayout l = Ui.col(this);
        l.setBackground(Ui.shape(getColor(R.color.card), Ui.dp(this, 20))); l.setClipToOutline(true);
        for (int i = 0; i < v.size(); i++) {
            if (i > 0) { View d = new View(this); d.setBackgroundColor(getColor(R.color.bg)); l.addView(d, Ui.lp(-1, Ui.dp(this, 1.5f), 0, Ui.dp(this, 18), 0, 0, 0)); }
            l.addView(v.get(i));
        }
        out.addView(l, Ui.fill(this, title == null ? 0 : 10));
    }
    private View word(String[] e) {
        LinearLayout c = Ui.col(this);
        int p = Ui.dp(this, 18); c.setPadding(p, Ui.dp(this, 13), p, Ui.dp(this, 13));
        LinearLayout r = Ui.row(this); r.setGravity(android.view.Gravity.BOTTOM);
        r.addView(Ui.text(this, e[0], 17, R.color.accent, true));
        if (!e[1].isEmpty()) r.addView(Ui.text(this, "okunuşu: " + e[1], 13.5f, R.color.muted, false), Ui.lp(0, -2, 1, Ui.dp(this, 10), 0, 0, Ui.dp(this, 1)));
        c.addView(r);
        c.addView(Ui.text(this, e[2], 15.5f, R.color.ink, false), Ui.fill(this, 3));
        return c;
    }
    private View topic(String[] e) {
        final LinearLayout c = Ui.col(this);
        final LinearLayout r = Ui.row(this);
        int p = Ui.dp(this, 18); r.setPadding(p, Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10)); r.setMinimumHeight(Ui.dp(this, 56));
        r.addView(Ui.text(this, e[0], 16.5f, R.color.ink, true), new LinearLayout.LayoutParams(0, -2, 1));
        final View arrow = Ui.icon(this, R.drawable.ic_down, R.color.muted, 22);
        r.addView(arrow);
        r.setBackground(Ui.touch(this, null, 0));
        c.addView(r);
        final LinearLayout in = Ui.col(this);
        in.setPadding(p, 0, p, Ui.dp(this, 18)); in.setVisibility(View.GONE);
        for (String s : e[2].split("\n")) {
            if (s.isEmpty()) { in.addView(new View(this), new LinearLayout.LayoutParams(-1, Ui.dp(this, 6))); continue; }
            int dot = s.matches("\\d\\. .*") ? 2 : 0;
            LinearLayout x = Ui.row(this); x.setGravity(android.view.Gravity.TOP);
            if (dot > 0) { TextView n = Ui.text(this, s.substring(0, 2), 15.5f, R.color.accent, true); x.addView(n, new LinearLayout.LayoutParams(Ui.dp(this, 24), -2)); }
            TextView t = Ui.text(this, dot > 0 ? s.substring(3) : s, 15.5f, R.color.ink, false);
            t.setLineSpacing(Ui.dp(this, 2), 1f);
            x.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            in.addView(x, Ui.fill(this, 7));
        }
        c.addView(in);
        r.setContentDescription(e[0] + ", açmak için dokunun");
        r.setOnClickListener(v -> { boolean open = in.getVisibility() != View.VISIBLE; in.setVisibility(open ? View.VISIBLE : View.GONE); arrow.animate().rotation(open ? 180 : 0).setDuration(160); });
        return c;
    }
}
