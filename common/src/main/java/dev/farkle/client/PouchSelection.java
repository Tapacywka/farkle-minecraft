package dev.farkle.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.farkle.game.DieKind;
import dev.farkle.table.Pouch;
import dev.farkle.table.TableNet;
import dev.farkle.table.TableNet.Handle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.List;

/** The viewer chooses six dice from their own pouch. Whatever they do with it is told to the others. */
final class PouchSelection {
    final List<DieKind> collection;
    private final FarkleSession session;
    final PouchSpread spread;
    private final FarkleSession.Die[] hits;
    private final DieHint hint = new DieHint();
    private long fullUntil, turnedAt;
    private float yaw, pitch;
    private boolean turned;

    PouchSelection(FarkleSession session, List<DieKind> collection) {
        this.session = session;
        this.collection = List.copyOf(collection);
        hits = new FarkleSession.Die[collection.size() + Pouch.ROW];
        Arrays.setAll(hits, i -> new FarkleSession.Die());
        long now = session.frameTime();
        spread = new PouchSpread(Pouch.open(collection, 0), session.ownSide(), false, session.audio, now, now);
        tell(Handle.Act.OPEN, -1);
    }

    private void tell(Handle.Act act, int die) {
        TableNet.toServer.accept(new Handle(session.table, act, die, yaw, pitch));
    }

    Pouch pouch() {
        return spread.pouch();
    }

    private int hit(double x, double y) {
        double best = .83;
        int target = -1;
        for (int i = 0; i < hits.length; i++) {
            var h = hits[i];
            if (h.screenR <= 0) continue;
            double distance = Math.hypot(x - h.screenX, y - h.screenY) / h.screenR;
            if (distance < best) {
                target = i;
                best = distance;
            }
        }
        return target;
    }

    void click(double x, double y, int button) {
        long now = session.frameTime();
        if (spread.busy(now)) return;
        if (pouch().held() >= 0) {
            if (button == 1) putBack(now);
            return;
        }
        int i = hit(x, y);
        if (i < 0) return;
        if (button == 1) {
            yaw = pitch = 0;
            spread.lift(i, now);
            tell(Handle.Act.LIFT, i);
        } else if (button == 0) {
            // Clicking a displaced house die also undoes the same exchange.
            if (i >= collection.size()) i = pouch().row().get(i - collection.size());
            if (i < 0) return;
            if (spread.swap(i, now)) tell(Handle.Act.SWAP, i);
            else fullUntil = now + 1200;
        }
    }

    void drag(double dx, double dy) {
        if (pouch().held() < 0) return;
        yaw += (float) dx * .025f;
        pitch += (float) dy * .025f;
        spread.turn(yaw, pitch);
        turned = true;
    }

    private void putBack(long now) {
        spread.putBack(now);
        tell(Handle.Act.PUT_BACK, -1);
    }

    /** @param duel whether the dice wait in the cup for another person */
    void key(int key, boolean duel) {
        long now = session.frameTime();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (spread.closing()) { // no need to wait for the menu until the pouch is at the belt
                if (pouch().end() == Pouch.End.CANCEL) session.selection = null;
            } else if (pouch().held() >= 0) {
                if (!spread.busy(now)) putBack(now);
            } else {
                session.audio.clear();
                spread.close(Pouch.End.CANCEL, now);
                tell(Handle.Act.CANCEL, -1);
            }
        } else if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                && pouch().held() < 0 && !spread.busy(now)) {
            spread.close(duel ? Pouch.End.STOW : Pouch.End.THROW, now);
            tell(duel ? Handle.Act.STOW : Handle.Act.THROW, -1);
        }
    }

    boolean done(long now) {
        if (turned && now - turnedAt >= 100) { // often enough to follow the hand
            turned = false;
            turnedAt = now;
            tell(Handle.Act.TURN, -1);
        }
        // The dice stay where they are until the one across the table is there to see them thrown.
        return spread.done(now) && (pouch().end() != Pouch.End.THROW || session.stranger.settled(now));
    }

    void hud(GuiGraphics g, Font font, int w, int h, int x, int y, boolean shift, long now) {
        spread.hover = -1;
        boolean busy = spread.busy(now);
        int held = pouch().held();
        if (busy && held < 0 && (spread.closing() || spread.opening(now))) return;
        if (!busy && held < 0) spread.hover = hit(x, y);
        int target = held >= 0 ? held : spread.hover;
        if (spread.hover >= 0) {
            var die = hits[spread.hover];
            FarkleScreen.marker(g, Math.round(die.screenX), Math.round(die.screenY), Math.round(.78f * die.screenR), false, true);
        }
        DieKind kind = target < 0 ? null : target < collection.size() ? collection.get(target) : DieKind.ORDINARY;
        hint.draw(g, font, w, h, kind, "", shift, held < 0, now);
        if (held >= 0) {
            PouchScreen.line(g, font, Component.translatable("farkle.pouch.rotate"), w, h - 18);
            return;
        }
        PouchScreen.line(g, font, Component.translatable(now < fullUntil ? "farkle.pouch.full" : "farkle.pouch.choose"), w, h - 33);
        g.drawString(font, Component.translatable("farkle.pouch.count", spread.taken(now)), 8, h - 15, FarkleScreen.GOLD);
        var label = Component.translatable("farkle.pouch.start");
        g.drawString(font, label, w - font.width(label) - 8, h - 15, FarkleScreen.TEXT);
    }

    void render(long now, Matrix4f clip, PoseStack pose, MultiBufferSource buffers, int light) {
        spread.render(now, clip, hits, pose, buffers, light);
        // The hands come into the picture as the viewer bends over the table. While they put the pouch away they stay in
        // it, although the viewer looks up already.
        float away = spread.gathering(now) != null ? 0 : .94f * (spread.closing() ? spread.leaving(now)
                : 1 - PickingHands.smooth((session.leanAmount(now) - .28f) / .72f));
        if (away >= .94f) return;
        var side = session.ownSide();
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        pose.translate(0, 0, away);
        float up = spread.closing() ? 1 - session.leanAmount(now) : 0;
        DiceTableRenderer.arms(spread.arm(true, now, up), spread.arm(false, now, up), pose, buffers, light);
        pose.popPose();
    }
}
