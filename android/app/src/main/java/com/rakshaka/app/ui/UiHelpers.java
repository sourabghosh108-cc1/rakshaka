package com.rakshaka.app.ui;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.rakshaka.app.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Shared UI formatting and lightweight card-building utilities.
 */
public final class UiHelpers {
    private static final SimpleDateFormat TIME_FORMAT =
            new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault());

    private UiHelpers() {
    }

    public static String formatTimestamp(long millis) {
        if (millis <= 0L) {
            return "Never";
        }
        return TIME_FORMAT.format(new Date(millis));
    }

    public static LinearLayout addStatusCard(
            Context context,
            ViewGroup parent,
            String title,
            String badgeText,
            int badgeColorRes,
            String detailText) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int pad = dp(context, 14);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(context, 10);
        card.setLayoutParams(cardParams);

        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(title);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tvTitle.setLayoutParams(titleParams);
        headerRow.addView(tvTitle);

        TextView tvBadge = new TextView(context);
        tvBadge.setText(badgeText);
        tvBadge.setTextColor(ContextCompat.getColor(context, badgeColorRes));
        tvBadge.setTextSize(12f);
        tvBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        headerRow.addView(tvBadge);

        card.addView(headerRow);

        TextView tvDetail = new TextView(context);
        tvDetail.setText(detailText);
        tvDetail.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvDetail.setTextSize(13f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 4);
        tvDetail.setLayoutParams(detailParams);
        card.addView(tvDetail);

        parent.addView(card);
        return card;
    }

    public static int dp(Context context, int value) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}
