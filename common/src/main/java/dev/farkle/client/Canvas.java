package dev.farkle.client;

import dev.farkle.FarkleConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The sheet every screen of the mod is drawn on. All of them have the same scale: a pixel of the font takes as many whole
 * pixels of the window as leave room for the widest page and keep the score and the keys clear of the dice.
 *
 * @param scale how large a pixel of the canvas is in the units of the game's own interface
 */
record Canvas(float scale, int width, int height) {
    /** The smallest canvas that everything fits on. */
    static final int LEAST_WIDTH = 520, LEAST_HEIGHT = 300;
    /** From the edge of the canvas to what is drawn beside the board. */
    static final int MARGIN = 8;
    private static final float TAN = (float) Math.tan(Math.toRadians(35)); // the table camera's FOV is 70
    private static final String[] KEYS = {"hold_die", "continue", "bank", "pass", "give_up"};

    /** @param width what the game calls the width of its window, and its height */
    static Canvas of(Font font, int width, int height) {
        float unit = (float) Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        float w = width * unit, h = height * unit;
        float most = Math.min(Math.min(w / LEAST_WIDTH, h / LEAST_HEIGHT), (w / 2 - fieldEdge() * h) / beside(font));
        int wish = Math.round(unit) + FarkleConfig.get().size.ordinal() - 1;
        // Only a window that is smaller than any page gets less than a whole pixel.
        float pixels = most < 1 ? Math.max(.25f, most) : Math.clamp(wish, 1, (int) most);
        return new Canvas(pixels / unit, Mth.ceil(w / pixels), Mth.ceil(h / pixels));
    }

    /** From the middle of the window to the edge of the dice field while dice are chosen, as a part of its height. */
    private static float fieldEdge() {
        float pitch = TableCamera.PICK_PITCH * Mth.DEG_TO_RAD, edge = (float) Board.FIELD_EDGE;
        float depth = (TableCamera.PICK_EYE.y - Board.DIE) * Mth.sin(pitch) + (TableCamera.PICK_EYE.z - edge) * Mth.cos(pitch);
        return edge / (2 * TAN * depth);
    }

    /** How much room the score and the keys need on either side of the dice. */
    private static int beside(Font font) {
        int most = Hud.scoreWidth(font);
        for (String key : KEYS) {
            String cap = key.equals("hold_die") ? FarkleScreen.leftClickName() : key.equals("give_up") ? "Esc" : "E";
            most = Math.max(most, font.width(Component.translatable("farkle.hint." + key)) + 6 + Hud.capWidth(font, cap));
        }
        return most + MARGIN + 2;
    }

    /** A length or a place in the units of the game's interface, on this canvas. */
    double on(double length) {
        return length / scale;
    }

    int at(double length) {
        return Mth.floor(length / scale);
    }

    /** How large a pixel of the marks on the dice is, the same for near and far ones. */
    int mark() {
        return Math.max(1, Math.round(height / 180f));
    }

    void begin(GuiGraphicsExtractor g) {
        g.pose().pushMatrix();
        g.pose().scale(scale, scale);
    }

    void end(GuiGraphicsExtractor g) {
        g.pose().popMatrix();
    }
}
