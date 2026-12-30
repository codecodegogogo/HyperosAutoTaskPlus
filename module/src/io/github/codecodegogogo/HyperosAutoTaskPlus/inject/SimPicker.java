package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 等宽卡槽选项复用宿主卡片背景与选中颜色；0 默认数据卡、1 卡1、2 卡2。 */
final class SimPicker {
    final LinearLayout row;
    private final TextView[] choices = new TextView[3];
    private int selection;

    SimPicker(Context context, int selected) {
        selection = valid(selected) ? selected : 0;
        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(InjectUi.dp(context, 13), InjectUi.dp(context, 7),
                InjectUi.dp(context, 13), InjectUi.dp(context, 20));
        for (int index = 0; index < choices.length; index++) {
            final int value = index;
            TextView option = new TextView(context);
            option.setText(name(index));
            option.setTextSize(16);
            option.setTypeface(option.getTypeface(), Typeface.BOLD);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(InjectUi.dp(context, 56));
            option.setPadding(InjectUi.dp(context, 8), InjectUi.dp(context, 12),
                    InjectUi.dp(context, 8), InjectUi.dp(context, 12));
            int background = InjectUi.appDrawable(context, "auto_task_select_address_item");
            if (background != 0) option.setBackgroundResource(background);
            option.setOnClickListener(view -> {
                selection = value;
                style(context);
            });
            option.setSelected(index == selection);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (index > 0) params.leftMargin = InjectUi.dp(context, 8);
            row.addView(option, params);
            choices[index] = option;
        }
        style(context);
    }
    private void style(Context context) {
        int accent = InjectUi.appColor(context, "task_default_add_action_text_color", 0xFF0D84FF);
        int normal = InjectUi.appColor(context, "task_default_task_title_color", Color.BLACK);
        for (int index = 0; index < choices.length; index++) {
            choices[index].setSelected(index == selection);
            choices[index].setTextColor(index == selection ? accent : normal);
        }
    }
    int selected() { return selection; }
    static boolean valid(int selection) { return selection >= 0 && selection <= 2; }
    static String name(int selection) {
        if (selection == 1) return InjectUi.zh() ? "卡1" : "SIM 1";
        if (selection == 2) return InjectUi.zh() ? "卡2" : "SIM 2";
        return InjectUi.zh() ? "默认数据卡" : "Default data SIM";
    }
}
