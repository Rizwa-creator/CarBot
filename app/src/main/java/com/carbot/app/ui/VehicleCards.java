package com.carbot.app.ui;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.carbot.app.R;
import com.carbot.app.data.VehicleType;

/** Shared look of a vehicle card (carousel and the Vehicle info popup). */
public final class VehicleCards {
    private VehicleCards() { }

    public static void bind(View card, VehicleType type) {
        ((ImageView) card.findViewById(R.id.vehIcon)).setImageResource(type.iconRes);
        ((TextView) card.findViewById(R.id.vehLabel)).setText(type.labelRes);
    }

    public static void style(Context c, View card, boolean selected) {
        int on = ContextCompat.getColor(c, R.color.cb_accent);
        int off = ContextCompat.getColor(c, R.color.cb_muted);
        card.setSelected(selected);
        ((ImageView) card.findViewById(R.id.vehIcon)).setColorFilter(selected ? on : off);
        ((TextView) card.findViewById(R.id.vehLabel)).setTextColor(selected ? on : off);
    }
}
