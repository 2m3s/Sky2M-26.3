package com.epic60869.sky2m.features.events;

import com.epic60869.sky2m.features.core.Sky2MLocation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

final class BingoCardScreen extends Screen {
    BingoCardScreen() {
        super(Component.literal("SkyBlock Bingo"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void centered(GuiGraphicsExtractor g, String text, int center, int y, int color) {
        g.text(font, text, center - font.width(text) / 2, y, color, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        var card = BingoCard.card();
        if (card == null) {
            centered(g, BingoCard.status(), width / 2, height / 2, 0xFFFFFFFF);
            return;
        }
        int cellWidth = Math.min(112, (width - 16) / 5);
        int cellHeight = Math.min(58, (height - 54) / 5);
        int left = (width - cellWidth * 5) / 2;
        int top = (height - cellHeight * 5) / 2;
        g.fill(left - 4, top - 25, left + 5 * cellWidth + 4, top + 5 * cellHeight + 22, 0xF0121821);
        centered(g, card.name() + " • " + BingoCard.summary(), width / 2, top - 17, 0xFFFFFFFF);
        for (int i = 0; i < card.goals().size(); i++) {
            var goal = card.goals().get(i);
            int x = left + i % 5 * cellWidth;
            int y = top + i / 5 * cellHeight;
            boolean hovered = mouseX >= x && mouseX < x + cellWidth && mouseY >= y && mouseY < y + cellHeight;
            boolean done = BingoCard.done(goal);
            int accent = done ? 0xFF66E39A : goal.community() ? 0xFFFFCC65 : 0xFF78C7FF;
            g.fill(x + 1, y + 1, x + cellWidth - 1, y + cellHeight - 1, hovered ? 0xFF38495D : 0xFF202D3C);
            g.fill(x + 1, y + 1, x + cellWidth - 1, y + 3, accent);
            String name = font.plainSubstrByWidth(goal.name(), cellWidth - 8);
            String state = done ? "Done" : goal.community() ? "Tier " + goal.tier() + "/" + goal.tiers().size() : "Personal";
            centered(g, name, x + cellWidth / 2, y + cellHeight / 2 - 9, 0xFFFFFFFF);
            centered(g, state, x + cellWidth / 2, y + cellHeight / 2 + 3, accent);
            if (hovered) {
                g.setTooltipForNextFrame(font, List.of(Component.literal(goal.name()).withColor(accent),
                    Component.literal(Sky2MLocation.strip(goal.lore())), Component.literal(BingoCard.detail(goal)).withColor(accent)),
                    Optional.empty(), mouseX, mouseY);
            }
        }
        centered(g, font.plainSubstrByWidth(BingoCard.status(), width - 16), width / 2,
            top + 5 * cellHeight + 7, 0xFFB9CCDE);
    }
}
