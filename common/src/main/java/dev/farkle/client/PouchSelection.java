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
    private final ScreenSpot[] hits;
    private final DieHint hint = new DieHint();
    private long fullUntil, turnedAt;
    private float yaw, pitch;
    private boolean turned;

    PouchSelection(FarkleSession session, List<DieKind> collection) {
        this.session = session;
        this.collection = List.copyOf(collection);
        hits = new ScreenSpot[collection.size() + Pouch.ROW];
        Arrays.setAll(hits, i -> new ScreenSpot());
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
            if (h.r <= 0) continue;
            double distance = h.distance(x, y) / h.r;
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
            if (spread.closing()) { // the menu comes at once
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
        if (turned && now - turnedAt >= 100) { // ten times a second
            turned = false;
            turnedAt = now;
            tell(Handle.Act.TURN, -1);
        }
        return spread.done(now);
    }

    void hud(GuiGraphics g, Font font, Canvas canvas, int x, int y, boolean shift, long now) {
        int w = canvas.width(), h = canvas.height();
        spread.hover = -1;
        boolean busy = spread.busy(now);
        int held = pouch().held();
        if (busy && held < 0 && (spread.closing() || spread.opening(now))) return;
        if (!busy && held < 0) spread.hover = hit(x, y);
        int target = held >= 0 ? held : spread.hover;
        if (spread.hover >= 0) {
            var die = hits[spread.hover];
            Hud.marker(g, canvas.at(die.x), canvas.at(die.y), canvas.at(.78f * die.r), canvas.mark(), false, true);
        }
        DieKind kind = target < 0 ? null : target < collection.size() ? collection.get(target) : DieKind.ORDINARY;
        hint.draw(g, font, w, kind, "", shift, held < 0, now);
        if (held >= 0) {
            Hud.line(g, font, Component.translatable("farkle.pouch.rotate"), w, h - 18);
            return;
        }
        Hud.line(g, font, Component.translatable(now < fullUntil ? "farkle.pouch.full" : "farkle.pouch.choose"), w,
                h - 33);
        var count = Component.translatable("farkle.pouch.count", spread.taken(now));
        Hud.shade(g, 8, h - 17, font.width(count), 8);
        g.drawString(font, count, 8, h - 17, Hud.GOLD);
        String keys = Component.translatable("farkle.pouch.start").getString();
        int wide = Hud.keysWidth(font, keys);
        Hud.shade(g, w - wide - 8, h - 17, wide, 8);
        Hud.keys(g, font, keys, w - wide - 8, h - 17, Hud.TEXT, true);
    }

    void render(long now, Matrix4f clip, PoseStack pose, MultiBufferSource buffers, int light) {
        spread.render(now, clip, hits, pose, buffers, light);
        // The hands come into the picture as the viewer bends over the table and stay in it while they put the pouch away.
        float away = spread.gathering(now) != null ? 0 : .94f * (spread.closing() ? spread.leaving(now)
                : 1 - Ease.smooth((session.camera.lean(now) - .28f) / .72f));
        if (away >= .94f) return;
        var side = session.ownSide();
        pose.pushPose();
        pose.translate(side.middle().x, side.middle().y, side.middle().z);
        pose.mulPose(side.turn());
        pose.translate(0, 0, away);
        float up = spread.closing() ? 1 - session.camera.lean(now) : 0;
        Props.arms(spread.arm(true, now, up), spread.arm(false, now, up), pose, buffers, light);
        pose.popPose();
    }
}
