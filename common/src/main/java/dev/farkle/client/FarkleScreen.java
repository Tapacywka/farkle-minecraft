package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.FarkleMod;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * HUD over the table, laid out like the reference: score sheet bottom-left, the actions with their keys bottom-right,
 * a status line on top, markers on dice and the help pages.
 * Every block sits on a soft dark backing, is scaled by whole screen pixels so the font stays crisp, and is kept
 * clear of the places dice and the cup can be. Dice and cup are drawn in the world by {@link DiceTableRenderer}.
 */
public class FarkleScreen extends Screen {

    private static final ResourceLocation PANEL = FarkleMod.id("hud_panel");
    private static final ResourceLocation KEYCAP = FarkleMod.id("keycap");
    static final int GOLD = 0xE6C47A;
    static final int TEXT = 0xEDE6D6;
    private static final int DIM = 0x9A9284;
    private static final int OFF = 0x6E6A64;
    private static final int YOU = 0x6CCBFF;
    private static final int BOT = 0xFF7A66;
    private static final int WARN = 0xFF9478;
    private static final int MARGIN = 10; // screen edge to the content of a block
    private static final int ROW = 17;    // one action line: key cap, hold bar, gap
    static final int SCORE_H = 50;
    static final int NAME_MAX = 62;
    private static final float TAN = (float) Math.tan(Math.toRadians(35)); // the table camera's FOV is 70
    /** Passing and giving up are held, not tapped, as in the reference. */
    private static final long HOLD_MS = 600;
    /** The time to decide is shown in red from here on. */
    private static final int HURRY_MS = 5000;
    private static final String[] ALL_HINTS = {"help", "hold_die", "continue", "bank", "pass", "give_up", "new_game", "leave", "close", "next_page", "previous_page"};
    private static boolean rulesSeen; // the help opens by itself at the first game of a run

    private static String leftClickName() {
        return Component.translatable("farkle.key.left_click").getString();
    }

    /** One action line: label, key caps, and what it does. Bounds are filled in when drawn, for clicks. */
    private static final class Hint {
        final Component label;
        final String keyName;
        final int key;
        final boolean enabled;
        final boolean hold;
        final Runnable action;
        int x0, y0, x1, y1;

        Hint(String label, String keyName, int key, boolean enabled, boolean hold, Runnable action) {
            this.label = Component.translatable("farkle.hint." + label);
            this.keyName = keyName;
            this.key = key;
            this.enabled = enabled;
            this.hold = hold;
            this.action = action;
        }
    }

    private final FarkleSession session;
    private final MatchMenu menu;
    private boolean hudWasHidden;
    private float yaw, pitch; // where the player looked before sitting down
    private int rulesPage; // 0 = closed
    private int holdKey = -1;
    private long holdStart;
    private boolean holdDone;
    private List<Hint> hints = List.of();
    private int[] navRect = new int[4];
    // Layout, worked out every frame.
    private float hud = 1;
    private float hintsBottom;

    FarkleScreen(FarkleSession session) {
        super(Component.translatable("farkle.title"));
        this.session = session;
        menu = new MatchMenu(session.game.settings, () -> FarkleClient.neighbours(session.table));
        java.util.UUID chosen = FarkleClient.chosen(session.table);
        if (chosen != null) menu.ask(chosen);
        else if (session.partner() != null) menu.ask(session.partner());
    }

    private boolean pendingPouch;
    /** The player has given up and only takes the dice back. */
    private boolean leaving;

    private void startMatch() {
        if (!session.configuring || session.hasNotice() && !session.invited()) return;
        var collection = dev.farkle.DicePouch.atTable(minecraft.player);
        if (!collection.isEmpty()) {
            if (!rulesSeen) {
                pendingPouch = true;
                showRules();
            } else session.selection = new PouchSelection(session, collection);
            return;
        }
        begin(java.util.List.of());
        hints = List.of();
        if (!rulesSeen) showRules();
    }

    /** Against the bot, with somebody nearby, or with the person who made or gets the offer. */
    private void begin(java.util.List<dev.farkle.game.DieKind> kit) {
        if (session.invited()) {
            session.playPerson(new MatchSettings(session.rival.target(), MatchSettings.DEFAULT.difficulty(),
                    MatchSettings.DEFAULT.style()), kit);
        } else if (menu.person()) session.playPerson(menu.settings(), kit);
        else if (menu.neighbour() != null) session.playNeighbour(menu.settings(), kit, menu.neighbour().id());
        else if (session.selection != null) session.beginKit(menu.settings(), session.selection.pouch());
        else session.newGame(menu.settings());
    }

    private void showRules() {
        rulesSeen = true;
        rulesPage = 1;
        hints = List.of();
        holdKey = -1;
    }

    private List<Hint> hints() {
        List<Hint> list = new ArrayList<>();
        if (rulesPage > 0) {
            list.add(new Hint("close", "Esc", GLFW.GLFW_KEY_ESCAPE, true, false, () -> rulesPage = 0));
            if (rulesPage > 1) {
                list.add(new Hint("previous_page", "A", GLFW.GLFW_KEY_A, true, false, () -> turnPage(-1)));
            }
            if (rulesPage < RulesPages.COUNT) {
                list.add(new Hint("next_page", "D", GLFW.GLFW_KEY_D, true, false, () -> turnPage(1)));
            }
            return list;
        }
        if (leaving) {
            list.add(new Hint("leave", "Esc", GLFW.GLFW_KEY_ESCAPE, true, false, this::onClose));
            return list;
        }
        FarkleGame game = session.game;
        list.add(new Hint("help", "T", GLFW.GLFW_KEY_T, true, false, this::showRules));
        if (game.phase == FarkleGame.Phase.OVER) {
            list.add(new Hint("new_game", "F", GLFW.GLFW_KEY_F, true, false, () -> {
                session.toMenu();
                holdKey = -1;
            }));
            list.add(new Hint("leave", "Esc", GLFW.GLFW_KEY_ESCAPE, true, false, this::onClose));
            return list;
        }
        // While the opponent plays or a throw is under way only help and giving up are offered.
        if (session.humanChoosing()) {
            // Informational only: the click must land on the die itself.
            list.add(new Hint("hold_die", leftClickName(), GLFW.GLFW_KEY_UNKNOWN, true, false, null));
            list.add(new Hint("continue", "E", GLFW.GLFW_KEY_E, session.canHumanRoll(), false, session::humanRoll));
            list.add(new Hint(game.nothingSelected() ? "pass" : "bank", "Q", GLFW.GLFW_KEY_Q, session.canHumanBank(), true, session::humanBank));
        }
        list.add(new Hint("give_up", "Esc", GLFW.GLFW_KEY_ESCAPE, true, true, () -> {
            leaving = session.giveUp();
            if (!leaving) onClose();
        }));
        return list;
    }

    private void turnPage(int step) {
        rulesPage = Math.clamp(rulesPage + step, 1, RulesPages.COUNT);
    }

    private Hint hintFor(int key) {
        for (Hint h : hints()) {
            if (h.action != null && h.key == key) {
                return h;
            }
        }
        return null;
    }

    @Override
    public void tick() {
        if (!FarkleClient.active(session) || minecraft.player == null || !minecraft.player.isAlive()
                || minecraft.player.distanceToSqr(session.table.getX() + 1, session.table.getY() + session.surface(),
                        session.table.getZ() + 1) > 64) {
            onClose();
            return;
        }
        session.look(minecraft.player);
        if (pendingPouch && rulesPage == 0) {
            pendingPouch = false;
            startMatch();
        }
        if (session.selection != null && session.selection.done(session.frameTime())) {
            var pouch = session.selection.pouch();
            if (pouch.end() != dev.farkle.table.Pouch.End.CANCEL
                    && session.selection.collection.equals(dev.farkle.DicePouch.atTable(minecraft.player))) {
                begin(pouch.kit());
            } else session.selection = null;
            return;
        }
        // The bot waits while the help is open; a throw already in the air still lands.
        if (rulesPage == 0 || session.playsPerson() || session.isThrowing()) {
            session.tick();
        }
        if (leaving && session.over()) {
            onClose();
            return;
        }
        if (holdKey >= 0 && !holdDone && Util.getMillis() - holdStart >= HOLD_MS) {
            holdDone = true;
            Hint h = hintFor(holdKey);
            if (h != null && h.enabled && h.hold) {
                h.action.run();
            }
        }
    }

    // --- layout ---

    private int guiScale() {
        return Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()));
    }

    // Reserve room beside the near edge of the dice field in the tilted view.
    private void layout() {
        int gs = guiScale();
        // Reserve the whole playable field, including rebounds near the rails.
        float pitch = FarkleSession.PICK_PITCH * (float)(Math.PI / 180);
        float depth = (FarkleSession.PICK_EYE.y - FarkleSession.DIE) * (float)Math.sin(pitch)
                + (FarkleSession.PICK_EYE.z - (float)FarkleSession.FIELD_EDGE) * (float)Math.cos(pitch);
        float diceLeft = width / 2f - (float)FarkleSession.FIELD_EDGE * height / (2 * TAN * depth);
        float diceRight = width - diceLeft;
        int scoreW = scoreWidth(font, playerName(), rivalName(), NAME_MAX);
        int hintsW = 0;
        for (String h : ALL_HINTS) {
            hintsW = Math.max(hintsW, font.width(Component.translatable("farkle.hint." + h)));
        }
        hintsW += 6 + Math.max(capWidth("Esc"), capWidth(leftClickName()));
        for (int k = gs; k >= 1; k--) {
            hud = k / (float) gs;
            if (MARGIN + scoreW * hud <= diceLeft && width - MARGIN - hintsW * hud >= diceRight) {
                break;
            }
        }
        hintsBottom = height - MARGIN;
    }

    // --- drawing ---

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        session.audio.playDue(session.frameTime(), session.table);
        if (session.selection != null) {
            session.selection.hud(graphics, font, width, height, mouseX, mouseY, hasShiftDown(), session.frameTime());
            return;
        }
        if (session.configuring && rulesPage == 0) {
            session.hovered = -1;
            hints = List.of();
            if (session.unloading() || session.asking) return;
            Component guest = session.company();
            if (guest != null) {
                // The table stays in sight while the one across chooses their dice.
                PouchScreen.line(graphics, font, Component.translatable("farkle.rival.choosing", guest), width, 12);
                PouchScreen.line(graphics, font, Component.translatable("farkle.rival.cancel"), width, height - 18);
            } else if (session.hasNotice()) menu.renderNotice(graphics, font, width, height, guiScale(), mouseX, mouseY, session.rival);
            else menu.render(graphics, font, width, height, guiScale(), mouseX, mouseY);
            return;
        }
        hints = hints();
        layout();
        if (rulesPage == 0) {
            FarkleGame game = session.game;
            session.hovered = session.humanChoosing() ? session.dieAt(mouseX, mouseY) : -1;
            RenderSystem.enableBlend();
            for (int i = 0; i < 6; i++) {
                FarkleSession.Die die = session.dice[i];
                boolean selected = game.selected[i];
                if (session.pickable(i) && (selected || i == session.hovered)) {
                    marker(graphics, Math.round(die.screenX), Math.round(die.screenY),
                            Math.round(die.screenR * 0.79f), selected, i == session.hovered);
                }
            }
            RenderSystem.disableBlend();
            drawScore(graphics, game);
            drawStatus(graphics, game);
            drawHints(graphics);
        } else {
            int goal = session.configuring ? menu.settings().target() : session.game.settings.target();
            navRect = RulesPages.render(graphics, font, width, height, rulesPage, playerName(), guiScale(), goal);
            drawHints(graphics);
            if (session.humanChoosing() && session.timeLeft(session.frameTime()) >= 0) drawStatus(graphics, session.game);
        }
        if (rulesPage > 0) session.hovered = -1;
    }

    // White inventory corners and an emerald check, also used in the help diagram.
    static void marker(GuiGraphics g, int x, int y, int r, boolean selected, boolean hovered) {
        int p = Math.max(1, Math.round(r / 9f));
        if (hovered) {
            for (int i = 0; i < 4; i++) {
                int a = (i & 1) == 0 ? x - r : x + r - 4 * p;
                int b = (i & 2) == 0 ? y - r : y + r - 4 * p;
                int u = (i & 1) == 0 ? a : a + 3 * p;
                int v = (i & 2) == 0 ? b : b + 3 * p;
                g.fill(a-p, v-p, a+5*p, v+2*p, 0xBC21160E);
                g.fill(u-p, b-p, u+2*p, b+5*p, 0xBC21160E);
                g.fill(a, v, a+4*p, v+p, 0xFFFFF8D9);
                g.fill(u, b, u+p, b+4*p, 0xFFFFF8D9);
            }
        }
        if (selected) {
            int a = x + r - 6*p, b = y - r - p;
            g.fill(a, b-p, a+7*p, b+6*p, 0xFF132D23);
            g.fill(a-p, b, a+8*p, b+5*p, 0xFF132D23);
            g.fill(a, b, a+7*p, b+5*p, 0xFF14714D);
            for (int i = 0; i < 5; i++) {
                int v = b + (3 - Math.abs(i-1))*p;
                g.fill(a+(1+i)*p, v, a+(2+i)*p, v+p, 0xFFBDFFBC);
            }
        }
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        RenderSystem.enableBlend();
        g.blitSprite(PANEL, x - 10, y - 8, w + 20, h + 16);
        RenderSystem.disableBlend();
    }

    private void drawScore(GuiGraphics g, FarkleGame game) {
        boolean you = game.current == FarkleGame.HUMAN;
        int selection = game.selectionScore();
        String name = playerName();
        g.pose().pushPose();
        g.pose().translate(MARGIN, height - MARGIN - SCORE_H * hud, 0);
        g.pose().scale(hud, hud, 1);
        panel(g, 0, 0, scoreWidth(font, name, rivalName(), NAME_MAX), SCORE_H);
        scoreTable(g, font, 0, 0, name, rivalName(), NAME_MAX, game.settings.target(), game.totals[FarkleGame.HUMAN], game.totals[FarkleGame.BOT],
                you ? game.turnScore : 0, you ? 0 : game.turnScore, you ? selection : 0, you ? 0 : selection);
        g.pose().popPose();
    }

    // One line in the middle of the top edge, quiet while a throw is played. Below it runs the time to decide.
    private void drawStatus(GuiGraphics g, FarkleGame game) {
        if (session.isThrowing() || leaving) {
            return;
        }
        long left = session.timeLeft(session.frameTime());
        boolean invalid = game.current == FarkleGame.HUMAN && !game.nothingSelected() && game.selectionScore() == 0;
        Component text = invalid ? Component.translatable("farkle.invalid") : status(game);
        int w = font.width(text) + 30;
        g.pose().pushPose();
        g.pose().translate(width / 2f, MARGIN - 4, 0);
        g.pose().scale(hud, hud, 1);
        panel(g, -w / 2, 0, w, left < 0 ? 8 : 24);
        if (left >= 0) {
            // The digits get larger room than they need, so nothing moves while they change.
            int color = left <= HURRY_MS ? WARN : game.current == FarkleGame.HUMAN ? GOLD : DIM, bar = w / 2 - 14;
            float part = left / (1000f * dev.farkle.game.TableMatch.DECISION_SECONDS);
            g.drawCenteredString(font, String.valueOf((left + 999) / 1000), 0, 13, color);
            for (int side = -1; side <= 1; side += 2) {
                int inner = side * 10, outer = side * bar, end = inner + Math.round((outer - inner) * part);
                g.fill(Math.min(inner, outer), 16, Math.max(inner, outer), 17, 0x30FFFFFF);
                g.fill(Math.min(inner, end), 16, Math.max(inner, end), 17, 0xFF000000 | color);
            }
        }
        g.fill(-w / 2 + 2, 4, -w / 2 + 10, 5, 0xB0000000 | GOLD);
        g.fill(w / 2 - 10, 4, w / 2 - 2, 5, 0xB0000000 | GOLD);
        g.drawCenteredString(font, text, 0, 0, invalid ? WARN : TEXT);
        g.pose().popPose();
    }

    private int capWidth(String key) {
        return Math.max(13, font.width(key) + 8);
    }

    private void drawCap(GuiGraphics g, String name, int x, int y, boolean enabled) {
        int width = capWidth(name);
        float tint = enabled ? 1 : 0.5f;
        RenderSystem.enableBlend();
        g.setColor(tint, tint, tint, 1);
        g.blitSprite(KEYCAP, x, y, width, 13);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        g.drawString(font, name, x + (width - font.width(name) + 1) / 2, y + 3, 0xFF2A2520, false);
    }

    // Right-aligned lines: label, key cap. A held action has a thin bar under its cap that fills while the key is held.
    private void drawHints(GuiGraphics g) {
        int w = 0;
        for (Hint h : hints) {
            w = Math.max(w, font.width(h.label) + 6 + capWidth(h.keyName));
        }
        int blockH = hints.size() * ROW - 2;
        float ax = width - MARGIN, ay = hintsBottom;
        g.pose().pushPose();
        g.pose().translate(ax, ay, 0);
        g.pose().scale(hud, hud, 1);
        panel(g, -w, -blockH, w, blockH);
        int y = -blockH;
        for (Hint h : hints) {
            int capW = capWidth(h.keyName);
            int capX = -capW;
            int labelX = capX - 6 - font.width(h.label);
            g.drawString(font, h.label, labelX, y + 3, h.enabled ? TEXT : OFF);
            drawCap(g, h.keyName, capX, y, h.enabled);
            if (h.hold) {
                g.fill(capX + 1, y + 14, capX + capW - 1, y + 15, h.enabled ? 0x50FFFFFF : 0x25FFFFFF);
                if (h.key == holdKey && h.enabled && !holdDone) {
                    float p = Math.min(1, (Util.getMillis() - holdStart) / (float) HOLD_MS);
                    g.fill(capX + 1, y + 14, capX + 1 + Math.round((capW - 2) * p), y + 15, 0xFF000000 | GOLD);
                }
            }
            h.x0 = Math.round(ax + (labelX - 3) * hud);
            h.y0 = Math.round(ay + (y - 2) * hud);
            h.x1 = Math.round(ax + 3 * hud);
            h.y1 = Math.round(ay + (y + 15) * hud);
            y += ROW;
        }
        g.pose().popPose();
    }

    private Hint hintAt(double x, double y) {
        for (Hint h : hints) {
            if (x >= h.x0 && x < h.x1 && y >= h.y0 && y < h.y1) {
                return h;
            }
        }
        return null;
    }

    private String playerName() {
        return Minecraft.getInstance().player.getName().getString();
    }

    private String rivalName() {
        return session.rival == null ? botName() : session.rival.name();
    }

    static String botName() {
        return Component.translatable("farkle.col.bot").getString();
    }

    static String shortName(Font font, String name, int max) {
        return font.width(name) <= max ? name : font.plainSubstrByWidth(name, max - font.width("...")) + "...";
    }

    private static int[] scoreColumns(Font font, String name, String rival, int nameMax) {
        int w1 = Math.max(Math.max(font.width("10000"), font.width(Component.translatable("farkle.col.goal"))),
                Math.max(font.width(Component.translatable("farkle.row.turn")), font.width(Component.translatable("farkle.row.selected")))) + 8;
        int w2 = Math.max(30, font.width(shortName(font, rival, nameMax)));
        return new int[]{Math.max(30, font.width(shortName(font, name, nameMax))), w1, w2};
    }

    static int scoreWidth(Font font, String name, String rival, int nameMax) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        return w[0] + w[1] + w[2] + 10;
    }

    /**
     * The score sheet: player | goal | opponent; rows: scored, this turn, selected. Also drawn on the help page.
     * Returns the x of the player's column.
     */
    static int scoreTable(GuiGraphics g, Font font, int left, int top, String name, String rival, int nameMax, int goal,
                          int scoredYou, int scoredBot, int turnYou, int turnBot, int selectedYou, int selectedBot) {
        int[] w = scoreColumns(font, name, rival, nameMax);
        int c0 = left + w[0] / 2;
        int s1 = left + w[0] + 5;
        int c1 = s1 + w[1] / 2;
        int s2 = s1 + w[1];
        int c2 = s2 + 5 + w[2] / 2;
        int right = s2 + 5 + w[2];
        g.drawCenteredString(font, shortName(font, name, nameMax), c0, top, GOLD);
        g.drawCenteredString(font, Component.translatable("farkle.col.goal"), c1, top, GOLD);
        g.drawCenteredString(font, shortName(font, rival, nameMax), c2, top, GOLD);
        g.fill(left, top + 12, right, top + 13, 0x60000000 | GOLD);
        g.drawCenteredString(font, String.valueOf(scoredYou), c0, top + 17, YOU);
        g.drawCenteredString(font, String.valueOf(goal), c1, top + 17, TEXT);
        g.drawCenteredString(font, String.valueOf(scoredBot), c2, top + 17, BOT);
        g.drawCenteredString(font, Component.translatable("farkle.row.turn"), c1, top + 29, DIM);
        g.drawCenteredString(font, String.valueOf(turnYou), c0, top + 29, TEXT);
        g.drawCenteredString(font, String.valueOf(turnBot), c2, top + 29, TEXT);
        g.drawCenteredString(font, Component.translatable("farkle.row.selected"), c1, top + 41, DIM);
        g.drawCenteredString(font, String.valueOf(selectedYou), c0, top + 41, TEXT);
        g.drawCenteredString(font, String.valueOf(selectedBot), c2, top + 41, TEXT);
        g.fill(s1 - 3, top + 15, s1 - 2, top + SCORE_H, 0x30FFFFFF);
        g.fill(s2 + 2, top + 15, s2 + 3, top + SCORE_H, 0x30FFFFFF);
        return c0;
    }

    private Component status(FarkleGame game) {
        if (game.phase == FarkleGame.Phase.OVER) {
            if (session.rival != null && session.rival.phase().ended()) {
                return Component.translatable("farkle.rival." + session.rival.phase().name().toLowerCase(java.util.Locale.ROOT), session.rival.name());
            }
            if (game.winner == FarkleGame.HUMAN) return Component.translatable("farkle.win");
            return session.rival == null ? Component.translatable("farkle.lose")
                    : Component.translatable("farkle.rival.wins", session.rival.name());
        }
        if (game.phase == FarkleGame.Phase.FARKLE) {
            return Component.translatable(session.late ? "farkle.late" : "farkle.farkle");
        }
        if (session.guestAway()) {
            return Component.translatable(session.fresh() ? "farkle.guest.coming" : "farkle.guest.away", session.rival.name());
        }
        long away = session.awayLeft(session.frameTime());
        if (away >= 0 && !session.humanChoosing()) {
            return Component.translatable("farkle.rival.away", session.rival.name(), (away + 999) / 1000);
        }
        if (game.current == FarkleGame.BOT) {
            return session.rival == null ? Component.translatable("farkle.bot_turn")
                    : Component.translatable("farkle.rival.turn", session.rival.name());
        }
        if (game.phase == FarkleGame.Phase.START) {
            return Component.translatable("farkle.your_turn");
        }
        return Component.translatable(game.hotDice ? "farkle.hot_dice" : "farkle.choose");
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // no blur or darkening: the table must stay visible
    }

    // --- input ---

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (session.selection != null) {
            session.selection.click(mouseX, mouseY, button);
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (session.configuring && rulesPage == 0) {
            if (session.company() != null || session.unloading() || session.asking) return true;
            return menuAction(session.hasNotice() ? menu.clickNotice(mouseX, mouseY, session.rival) : menu.click(mouseX, mouseY));
        }
        Hint h = hintAt(mouseX, mouseY);
        if (h != null) {
            if (h.enabled && h.action != null && !(rulesPage > 0 && h.key == GLFW.GLFW_KEY_ESCAPE)) {
                h.action.run(); // a click is deliberate enough: no hold needed
            }
            return true;
        }
        if (rulesPage > 0) {
            if (mouseX >= navRect[0] && mouseX < navRect[2] && mouseY >= navRect[1] && mouseY < navRect[3]) {
                turnPage(mouseX < (navRect[0] + navRect[2]) / 2.0 ? -1 : 1);
            }
            return true;
        }
        int die = session.dieAt(mouseX, mouseY);
        if (die >= 0) {
            session.humanToggle(die);
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (session.selection == null) return super.mouseDragged(x,y,button,dx,dy);
        session.selection.drag(dx,dy);
        return true;
    }

    private boolean menuAction(MatchMenu.Action action) {
        switch (action) {
            case START -> startMatch();
            case HELP -> showRules();
            case LEAVE -> onClose();
            case BACK -> session.toMenu();
            case NONE -> { }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (session.selection != null) {
            session.selection.key(keyCode, session.invited() || menu.person() || menu.neighbour() != null);
            return true;
        }
        if (session.configuring && rulesPage == 0 && (session.unloading() || session.asking) && keyCode != GLFW.GLFW_KEY_ESCAPE) return true;
        if (session.configuring && rulesPage == 0) return menuAction(session.hasNotice() ? MatchMenu.keyNotice(keyCode, session.rival) : menu.key(keyCode));
        if (rulesPage > 0 && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            turnPage(keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
            return true;
        }
        Hint h = hintFor(keyCode);
        if (h == null) {
            return keyCode == GLFW.GLFW_KEY_ESCAPE || super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (!h.enabled) {
            return true;
        }
        if (h.hold) {
            if (holdKey != keyCode) { // key repeat must not restart the hold
                holdKey = keyCode;
                holdStart = Util.getMillis();
                holdDone = false;
            }
        } else {
            h.action.run();
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == holdKey) {
            holdKey = -1;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    // Hide hotbar, crosshair and chat while at the table, like F1; the screen itself still draws.
    @Override
    public void added() {
        Minecraft mc = Minecraft.getInstance(); // the minecraft field is not set yet in added()
        hudWasHidden = mc.options.hideGui;
        mc.options.hideGui = true;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
    }

    @Override
    public void removed() {
        Minecraft mc = Minecraft.getInstance();
        mc.options.hideGui = hudWasHidden;
        if (mc.player != null) {
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        }
        session.hide();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
