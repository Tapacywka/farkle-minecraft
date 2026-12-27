package dev.farkle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.farkle.DicePouch;
import dev.farkle.FarkleConfig;
import dev.farkle.FarkleMod;
import dev.farkle.game.DieKind;
import dev.farkle.game.FarkleGame;
import dev.farkle.game.MatchSettings;
import dev.farkle.game.Stake;
import dev.farkle.table.Pouch;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The HUD over the table: score sheet bottom-left, the actions with their keys bottom-right, a status line on top, markers on
 * dice and the help pages. Every block has a soft dark backing, is scaled by whole screen pixels and keeps clear of dice and
 * cup.
 */
public class FarkleScreen extends Screen {
    private static final ResourceLocation KEYCAP = FarkleMod.id("keycap");
    private static final int MARGIN = Canvas.MARGIN;
    private static final int ROW = 17; // one action line: key cap, hold bar, gap
    /** How long passing and giving up are held. */
    private static final long HOLD_MS = 600;
    /** The time to decide is shown in red from here on. */
    private static final int HURRY_MS = 5000;
    private static boolean rulesSeen; // the help opens by itself at the first game of a run
    private final FarkleSession session;
    private final MatchMenu menu;
    private boolean hudWasHidden;
    private float yaw, pitch; // where the player looked before sitting down
    private int rulesPage; // 0 = closed
    private @Nullable SettingsPage settings;
    private int holdKey = -1;
    private long holdStart;
    private boolean holdDone;
    private List<Hint> hints = List.of();
    private int[] navRect = new int[4];
    /** What everything here is drawn on, worked out every frame. */
    private Canvas canvas = new Canvas(1, 1, 1);
    private boolean pendingPouch;
    /** What the player puts on the table for the match that is about to begin. */
    private Stake stake = Stake.NONE;
    /** The player has given up and only takes the dice back. */
    private boolean leaving;

    FarkleScreen(FarkleSession session) {
        super(Component.translatable("farkle.title"));
        this.session = session;
        menu = new MatchMenu(session.game.settings, () -> FarkleClient.neighbours(session.table), MatchMenu.Means::now);
        UUID chosen = FarkleClient.chosen(session.table);
        if (chosen != null) menu.ask(chosen);
        else if (session.partner() != null) menu.ask(session.partner());
    }

    static String leftClickName() {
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

    private void startMatch() {
        if (!session.configuring || session.hasNotice() && !session.invited()) return;
        Stake paid = session.invited() ? menu.answer(session.rival.stake()) : menu.stake();
        if (paid == null) return;
        stake = paid;
        var collection = DicePouch.atTable(minecraft.player, stakedDie());
        if (!collection.isEmpty()) {
            if (!rulesSeen && FarkleConfig.get().help) {
                pendingPouch = true;
                showRules();
            } else session.selection = new PouchSelection(session, FarkleSession.ownMake(), collection, stakedDie());
            return;
        }
        begin(List.of());
        hints = List.of();
        if (!rulesSeen && FarkleConfig.get().help) showRules();
    }

    private @Nullable DieKind stakedDie() {
        return stake.dice().isEmpty() ? null : stake.dice().getFirst();
    }

    /** Against the bot, with somebody nearby, or with the person who made or gets the offer. */
    private void begin(List<DieKind> kit) {
        if (FarkleConfig.get().remember && !session.invited()) {
            FarkleConfig.get().last = menu.settings();
            FarkleConfig.save();
        }
        if (session.invited()) {
            session.playPerson(new MatchSettings(session.rival.target(), MatchSettings.DEFAULT.difficulty(),
                    MatchSettings.DEFAULT.style()), kit, stake);
        } else if (menu.person()) session.playPerson(menu.settings(), kit, stake);
        else if (menu.neighbour() != null) session.playNeighbour(menu.settings(), kit, menu.neighbour().id(), stake);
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
            list.add(new Hint("new_game", "F", GLFW.GLFW_KEY_F, session.stakes.gone(session.frameTime()), false, () -> {
                session.toMenu();
                holdKey = -1;
            }));
            list.add(new Hint("leave", "Esc", GLFW.GLFW_KEY_ESCAPE, true, false, this::onClose));
            return list;
        }
        // While the opponent plays or a throw is under way only help and giving up are offered.
        if (session.choosing()) {
            // Only a note: the click goes to the die itself.
            list.add(new Hint("hold_die", leftClickName(), GLFW.GLFW_KEY_UNKNOWN, true, false, null));
            list.add(new Hint("continue", "E", GLFW.GLFW_KEY_E, session.canRoll(), false, session::throwRest));
            list.add(new Hint(game.nothingSelected() ? "pass" : "bank", "Q", GLFW.GLFW_KEY_Q, session.canBank(), true,
                    session::bank));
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

    private @Nullable Hint hintFor(int key) {
        for (Hint h : hints()) {
            if (h.action != null && h.key == key) return h;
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
            if (pouch.end() != Pouch.End.CANCEL
                    && session.selection.collection.equals(DicePouch.atTable(minecraft.player, stakedDie()))) {
                begin(pouch.kit());
            } else session.selection = null;
            return;
        }
        // The bot waits while the help is open; a throw already in the air still lands.
        if (rulesPage == 0 || session.playsPerson() || session.isThrowing()) session.tick();
        if (leaving && session.settled()) {
            onClose();
            return;
        }
        if (holdKey >= 0 && !holdDone && Util.getMillis() - holdStart >= HOLD_MS) {
            holdDone = true;
            Hint h = hintFor(holdKey);
            if (h != null && h.enabled && h.hold) h.action.run();
        }
    }

    // --- drawing ---

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        session.audio.playDue(session.frameTime(), session.table);
        canvas = Canvas.of(font, width, height);
        canvas.begin(graphics);
        draw(graphics, mouseX, mouseY);
        canvas.end(graphics);
    }

    private void draw(GuiGraphics graphics, int mouseX, int mouseY) {
        int width = canvas.width(), height = canvas.height(), x = canvas.at(mouseX), y = canvas.at(mouseY);
        if (session.selection != null) {
            session.selection.hud(graphics, font, canvas, mouseX, mouseY, hasShiftDown(), session.frameTime());
            return;
        }
        if (settings != null) {
            settings.render(graphics, font, width, height, x, y);
            return;
        }
        if (session.configuring && rulesPage == 0) {
            session.hovered = -1;
            hints = List.of();
            if (session.unloading() || session.asking) return;
            Component guest = session.company();
            if (guest != null) {
                // The table stays in sight while the one across chooses their dice.
                Hud.line(graphics, font, Component.translatable("farkle.rival.choosing", guest), width, 12);
                Hud.line(graphics, font, Component.translatable("farkle.rival.cancel").append("  Esc"), width, height - 18);
            } else if (session.hasNotice()) menu.renderNotice(graphics, font, width, height, x, y, session.rival);
            else menu.render(graphics, font, width, height, x, y);
            return;
        }
        hints = hints();
        if (rulesPage == 0) {
            FarkleGame game = session.game;
            session.hovered = session.choosing() ? session.dieAt(mouseX, mouseY) : -1;
            RenderSystem.enableBlend();
            for (int i = 0; i < 6; i++) {
                ScreenSpot spot = session.dice[i].spot;
                boolean selected = game.selected[i];
                if (session.pickable(i) && (selected || i == session.hovered)) {
                    Hud.marker(graphics, canvas.at(spot.x), canvas.at(spot.y), canvas.at(spot.r * .79f), canvas.mark(), selected,
                            i == session.hovered);
                }
            }
            RenderSystem.disableBlend();
            drawScore(graphics, game);
            drawStatus(graphics, game);
            if (FarkleConfig.get().keys) drawHints(graphics);
        } else {
            int goal = session.configuring ? menu.settings().target() : session.game.settings.target();
            navRect = RulesPages.render(graphics, font, width, height, rulesPage, playerName(), goal);
            drawHints(graphics);
            if (session.choosing() && session.timeLeft(session.frameTime()) >= 0) drawStatus(graphics, session.game);
        }
        if (rulesPage > 0) session.hovered = -1;
    }

    private void drawScore(GuiGraphics g, FarkleGame game) {
        boolean you = game.current == FarkleGame.HOST;
        int selection = game.selectionScore();
        String name = playerName();
        g.pose().pushPose();
        g.pose().translate(MARGIN, canvas.height() - MARGIN - Hud.SCORE_H, 0);
        Hud.panel(g, 0, 0, Hud.scoreWidth(font, name, rivalName()), Hud.SCORE_H);
        Hud.scoreTable(g, font, 0, 0, name, rivalName(), game.settings.target(), game.totals[FarkleGame.HOST],
                game.totals[FarkleGame.RIVAL],
                you ? game.turnScore : 0, you ? 0 : game.turnScore, you ? selection : 0, you ? 0 : selection);
        if (!session.stakes.isEmpty()) drawStakes(g, game);
        g.pose().popPose();
    }

    // A line above the score sheet: what lies on the table, and who gets it in the end.
    private void drawStakes(GuiGraphics g, FarkleGame game) {
        boolean over = game.phase == FarkleGame.Phase.OVER, won = over && game.winner == FarkleGame.HOST;
        Stake shown = over && !won ? session.stakes.of(FarkleGame.HOST) : session.stakes.pot();
        if (won) shown = shown.plus(Stake.of(0, session.gift));
        Component title = Component.translatable("farkle.stake." + (!over ? "table" : won ? "won" : "lost"));
        int wide = Math.max(Hud.scoreWidth(font, playerName(), rivalName()), font.width(title) + 8 + Hud.stakeWidth(font, shown));
        Hud.panel(g, 0, -34, wide, 10);
        g.drawString(font, title, 0, -33, Hud.GOLD);
        Hud.stake(g, font, shown, wide - Hud.stakeWidth(font, shown), -33);
    }

    // One line in the middle of the top edge, quiet while a throw is played. Below it runs the time to decide.
    private void drawStatus(GuiGraphics g, FarkleGame game) {
        if (session.isThrowing() || leaving) return;
        long left = session.timeLeft(session.frameTime());
        boolean invalid = game.current == FarkleGame.HOST && !game.nothingSelected() && game.selectionScore() == 0;
        Component text = invalid ? Component.translatable("farkle.invalid") : status(game);
        int w = font.width(text) + 30;
        g.pose().pushPose();
        g.pose().translate(canvas.width() / 2f, MARGIN - 2, 0);
        Hud.panel(g, -w / 2, 0, w, left < 0 ? 8 : 24);
        if (left >= 0) {
            // The seconds, with a line on both sides that becomes shorter.
            int color = left <= HURRY_MS ? Hud.WARN : game.current == FarkleGame.HOST ? Hud.GOLD : Hud.DIM, bar = w / 2 - 14;
            float part = left / (1000f * FarkleClient.rules.decision());
            g.drawCenteredString(font, String.valueOf((left + 999) / 1000), 0, 13, color);
            for (int side = -1; side <= 1; side += 2) {
                int inner = side * 10, outer = side * bar, end = inner + Math.round((outer - inner) * part);
                g.fill(Math.min(inner, outer), 16, Math.max(inner, outer), 17, 0x30FFFFFF);
                g.fill(Math.min(inner, end), 16, Math.max(inner, end), 17, 0xFF000000 | color);
            }
        }
        g.fill(-w / 2 + 2, 4, -w / 2 + 10, 5, 0xB0000000 | Hud.GOLD);
        g.fill(w / 2 - 10, 4, w / 2 - 2, 5, 0xB0000000 | Hud.GOLD);
        g.drawCenteredString(font, text, 0, 0, invalid ? Hud.WARN : Hud.TEXT);
        g.pose().popPose();
    }

    private void drawCap(GuiGraphics g, String name, int x, int y, boolean enabled) {
        int width = Hud.capWidth(font, name);
        float tint = enabled ? 1 : .5f;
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
        for (Hint h : hints) w = Math.max(w, font.width(h.label) + 6 + Hud.capWidth(font, h.keyName));
        int blockH = hints.size() * ROW - 2;
        int ax = canvas.width() - MARGIN, ay = canvas.height() - MARGIN;
        g.pose().pushPose();
        g.pose().translate(ax, ay, 0);
        Hud.panel(g, -w, -blockH, w, blockH);
        int y = -blockH;
        for (Hint h : hints) {
            int capW = Hud.capWidth(font, h.keyName);
            int capX = -capW;
            int labelX = capX - 6 - font.width(h.label);
            g.drawString(font, h.label, labelX, y + 3, h.enabled ? Hud.TEXT : Hud.OFF);
            drawCap(g, h.keyName, capX, y, h.enabled);
            if (h.hold) {
                g.fill(capX + 1, y + 14, capX + capW - 1, y + 15, h.enabled ? 0x50FFFFFF : 0x25FFFFFF);
                if (h.key == holdKey && h.enabled && !holdDone) {
                    float p = Math.min(1, (Util.getMillis() - holdStart) / (float) HOLD_MS);
                    g.fill(capX + 1, y + 14, capX + 1 + Math.round((capW - 2) * p), y + 15, 0xFF000000 | Hud.GOLD);
                }
            }
            h.x0 = ax + labelX - 3;
            h.y0 = ay + y - 2;
            h.x1 = ax + 3;
            h.y1 = ay + y + 15;
            y += ROW;
        }
        g.pose().popPose();
    }

    private @Nullable Hint hintAt(double x, double y) {
        for (Hint h : hints) {
            if (x >= h.x0 && x < h.x1 && y >= h.y0 && y < h.y1) return h;
        }
        return null;
    }

    private String playerName() {
        return Minecraft.getInstance().player.getName().getString();
    }

    private String rivalName() {
        return session.rival == null ? Hud.botName() : session.rival.name();
    }

    private Component status(FarkleGame game) {
        if (game.phase == FarkleGame.Phase.OVER) {
            if (session.rival != null && session.rival.phase().ended()) {
                return Component.translatable("farkle.rival." + session.rival.phase().name().toLowerCase(Locale.ROOT),
                        session.rival.name());
            }
            if (game.winner == FarkleGame.HOST) {
                return session.gift == null ? Component.translatable("farkle.win")
                        : Component.translatable("farkle.stake.gift", rivalName(), Hud.name(session.gift));
            }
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
        if (away >= 0 && !session.choosing()) {
            return Component.translatable("farkle.rival.away", session.rival.name(), (away + 999) / 1000);
        }
        if (game.current == FarkleGame.RIVAL) {
            return session.rival == null ? Component.translatable("farkle.bot_turn")
                    : Component.translatable("farkle.rival.turn", session.rival.name());
        }
        if (game.phase == FarkleGame.Phase.START) return Component.translatable("farkle.your_turn");
        return Component.translatable(game.hotDice ? "farkle.hot_dice" : "farkle.choose");
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // no blur or darkening
    }

    // --- input ---

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (session.selection != null) {
            session.selection.click(mouseX, mouseY, button);
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        double x = canvas.on(mouseX), y = canvas.on(mouseY);
        if (settings != null) return settingsAction(settings.click(x, y));
        if (session.configuring && rulesPage == 0) {
            if (session.company() != null || session.unloading() || session.asking) return true;
            return menuAction(session.hasNotice() ? menu.clickNotice(x, y, session.rival) : menu.click(x, y));
        }
        Hint h = hintAt(x, y);
        if (h != null) {
            if (h.enabled && h.action != null && !(rulesPage > 0 && h.key == GLFW.GLFW_KEY_ESCAPE)) {
                h.action.run(); // a click counts without holding
            }
            return true;
        }
        if (rulesPage > 0) {
            if (x >= navRect[0] && x < navRect[2] && y >= navRect[1] && y < navRect[3]) {
                turnPage(x < (navRect[0] + navRect[2]) / 2.0 ? -1 : 1);
            }
            return true;
        }
        int die = session.dieAt(mouseX, mouseY);
        if (die >= 0) {
            session.toggle(die);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (session.selection == null) return super.mouseDragged(x, y, button, dx, dy);
        session.selection.drag(dx, dy);
        return true;
    }

    private boolean settingsAction(SettingsPage.Action action) {
        if (action == SettingsPage.Action.CLOSE) {
            settings.keep();
            settings = null;
        }
        return true;
    }

    private boolean menuAction(MatchMenu.Action action) {
        switch (action) {
            case SETTINGS -> settings = new SettingsPage();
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
        if (settings != null) return settingsAction(settings.key(keyCode));
        if (session.selection != null) {
            session.selection.key(keyCode, session.invited() || menu.person() || menu.neighbour() != null);
            return true;
        }
        if (session.configuring && rulesPage == 0 && (session.unloading() || session.asking) && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            return true;
        }
        if (session.configuring && rulesPage == 0) {
            return menuAction(session.hasNotice() ? menu.keyNotice(keyCode, session.rival) : menu.key(keyCode));
        }
        if (rulesPage > 0 && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            turnPage(keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
            return true;
        }
        Hint h = hintFor(keyCode);
        if (h == null) return keyCode == GLFW.GLFW_KEY_ESCAPE || super.keyPressed(keyCode, scanCode, modifiers);
        if (!h.enabled) return true;
        if (h.hold) {
            if (holdKey != keyCode) { // key repeat does not restart the hold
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
        if (keyCode == holdKey) holdKey = -1;
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    // Hides hotbar, crosshair and chat while at the table, like F1.
    @Override
    public void added() {
        Minecraft mc = Minecraft.getInstance();
        hudWasHidden = mc.options.hideGui;
        mc.options.hideGui = true;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
    }

    @Override
    public void removed() {
        if (settings != null) settings.keep();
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
