package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.text.InputType;
import java.util.ArrayList;
import java.util.List;

final class SignalEditor {
    private SignalEditor() {}

    static void show(Context context, SignalConditionItem item, Runnable confirm) {
        String[] labels = InjectUi.zh()
                ? new String[]{"信号低于", "信号不低于", item.isMobile() ? "无服务" : "未连接",
                        item.isMobile() ? "有服务" : "已连接"}
                : new String[]{"Below", "At least", item.isMobile() ? "No service" : "Disconnected",
                        item.isMobile() ? "In service" : "Connected"};
        List<CardPicker.Spec> cards = new ArrayList<>();
        for (int index = 0; index < labels.length; index++) {
            CardPicker.Spec card = index < 2
                    ? new CardPicker.Spec(labels[index], new String[]{"dBm"}, item.getThresholdDbm(), 0)
                    : new CardPicker.Spec(labels[index]);
            card.checkAtEnd = true;
            if (index < 2) {
                card.inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED;
                card.maxDigits = 4;
                card.minAmount = item.isMobile() ? -160 : -126;
                card.maxAmount = -1;
                card.invalidAmountMessage = InjectUi.zh() ? "请输入 " + card.minAmount + " 到 -1"
                        : "Enter " + card.minAmount + " to -1";
            }
            cards.add(card);
        }
        SimPicker sim = item.isMobile() ? new SimPicker(context, item.getSimSelection()) : null;
        CardPicker.show(context, item.h(), cards, item.getComparison(), sim == null ? null : sim.row, (index, amount, unit) -> {
            item.set(index, index < 2 ? amount : item.getThresholdDbm());
            if (sim != null) item.setSimSelection(sim.selected());
            if (confirm != null) confirm.run();
        });
    }
}
