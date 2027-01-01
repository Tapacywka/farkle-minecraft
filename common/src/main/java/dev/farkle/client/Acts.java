package dev.farkle.client;

import java.util.ArrayList;
import java.util.List;

import static dev.farkle.client.Act.*;

/** What everybody does at the end of a match and in between. Places at the table are in blocks, all others in pixels. */
final class Acts {
    /** In the order of the ways to sit: first those on a stool, then those on the floor. */
    private static final List<Sitting> WAYS = new ArrayList<>(Sitting.STOOL);

    static {
        WAYS.addAll(Sitting.GROUND);
    }

    private static final List<Act> WINS = List.of(
            // Turns to the table, slaps its edge and spreads the arms: well?
            new Act(6.4).calm(.11).look(0, .6, 0).nod(.05, .7, .08).back(.05, .85, .04, .03, .04)
                    .hand(RIGHT, .05, .85, chest(7.4, 13.2, -7.2), 1, 0, 0).back(.8, 1.15, .18, 0, 0)
                    .strike(RIGHT, .84, 1.12, table(.31, .182, .87)).elbow(RIGHT, .8, -.55, .25)
                    .beat(BACK, 1.12, 1.5, 2.6, .035, 0, 0).beat(HEAD, 1.12, 1.55, 2.3, .07, 0, 0)
                    .back(1.7, 2.6, -.08, .02, 0).nod(1.75, 2.6, -.07).shrug(1.8, 2.6, 1.5)
                    .hand(RIGHT, 1.75, 2.75, chest(12.9, 7.6, -5), .7, .6, -1)
                    .hand(LEFT, 1.68, 2.75, chest(-12.9, 7.6, -5), -.7, 1.4, -1.4).elbow(LEFT, -.8, -.55, .25)
                    .beat(RIGHT, 2.8, 3.7, 1.11, .25, .8, 0).beat(LEFT, 2.8, 3.7, 1.11, -.25, .8, 0)
                    .look(2.7, 3.3, .12).look(3.4, 4, -.05).shrug(3.6, 4.3, 0).back(4.4, 6).head(4.4, 5.9)
                    .hand(RIGHT, 4.3, 5.9, null, 1, .8, -3.2).hand(LEFT, 4.25, 5.75, null, -.8, 1, -.8)
                    .sound("down", .2, 1.12),
            // Hands behind the head, the free leg swings wider.
            new Act(7.4).calm(.12).back(0, .5, -.12, 0, 0).back(.45, 1.8, -.31, 0, 0).nod(.2, .7, .1)
                    .nod(.7, 1.9, -.05).look(.1, .9, 0).waist(.45, 1.7, 0, 0, -.5)
                    .hand(RIGHT, .05, 1.25, chest(13, 13, -3), .5, 0, -1.2)
                    .hand(RIGHT, .55, 1.9, head(5.1, 3.2, 2.5), 1.6, .4, 0)
                    .hand(LEFT, .17, 1.37, chest(-13, 13, -3), -.5, 0, -1.2)
                    .hand(LEFT, .67, 2.02, head(-5.1, 3.2, 2.5), -1.6, .4, 0).elbow(RIGHT, .85, -.1, -.55)
                    .elbow(LEFT, -.85, -.1, -.55).shrug(2, 2.7, .6).shrug(2.8, 3.7, 0)
                    .beat(BACK, 2, 4, .5, -.035, 0, 0).beat(LEFT_FOOT, 1.6, 4.7, .97, 0, 1.3, -3.1).look(2.6, 3.3, .16)
                    .look(3.7, 4.4, -.06).hand(LEFT, 4.7, 6.2, chest(-12.6, 12, -3.6), -2.2, 0, 0)
                    .hand(LEFT, 5.35, 7, null, -1.4, 0, -1.2).hand(RIGHT, 4.85, 6.35, chest(12.6, 12, -3.6), 2.2, 0, 0)
                    .hand(RIGHT, 5.5, 7.15, null, 1.4, 0, -1.2).back(5.2, 7.1).waist(5.2, 7, 0, 0, 0).head(5.2, 7),
            // Drums on the edge with both fists, gathers and throws one of them up.
            new Act(7).calm(.1).back(0, .65, .3, 0, 0).nod(0, .6, .1).look(0, .55, 0)
                    .hand(RIGHT, 0, .68, table(.24, .182, .87), .4, 1.6, 0)
                    .hand(LEFT, .05, .73, table(-.24, .182, .87), -.4, 1.6, 0).taps(RIGHT, .75, 2.11, 2.2, 0, 2, .4)
                    .taps(LEFT, .98, 2.34, 2.2, 0, 2, .4).beat(HEAD, .75, 2.3, 2.2, .04, 0, 0)
                    .back(2.3, 3.4, -.1, 0, .08).nod(2.35, 3.45, -.2)
                    .hand(RIGHT, 2.4, 3.55, chest(8.2, 19.6, -1.4), 1.2, 0, -2.4)
                    .hand(LEFT, 2.45, 3.4, table(-.3, .182, .88), 0, .5, 0).elbow(RIGHT, .6, -.15, -.75)
                    .beat(RIGHT, 3.65, 4.3, 1.54, -.25, -2.2, -.8).beat(RIGHT, 4.25, 4.95, 1.43, -.15, -1.2, -.5)
                    .beat(BACK, 3.65, 4.3, 1.54, .035, 0, 0).beat(BACK, 4.25, 4.95, 1.43, .02, 0, 0)
                    .beat(HEAD, 3.7, 4.35, 1.54, .05, 0, 0).hand(RIGHT, 5.05, 6.55, null, 1, 0, -2)
                    .hand(LEFT, 5.2, 6.3, null, 0, .6, 0).back(5.05, 6.7).head(5.1, 6.6)
                    .sound("down", .14, 1.2, 1.43, 1.66, 1.89, 2.11, 2.34),
            // A fist is pulled down to the chest, and a short nod.
            new Act(4.8).back(.05, .65, -.01, -.03, .1).look(.05, .55, 0).nod(.05, .55, 0)
                    .hand(RIGHT, .05, .72, chest(6.4, 13.4, -7.8), .8, 0, -1)
                    .hand(RIGHT, .64, 1.14, chest(5.2, 9.3, -7)).elbow(RIGHT, .5, -.82, .25)
                    .back(.62, 1.12, .11, .05, -.12).shrug(.62, 1.05, .7).shrug(1.5, 2.3, 0)
                    .beat(HEAD, 1.45, 2.05, 1.67, .27, 0, 0).beat(BACK, 1.5, 2.1, 1.67, .025, 0, 0)
                    .beat(RIGHT, 1.5, 2.1, 1.67, 0, -.5, .2).hand(RIGHT, 2.9, 4.1, null, .3, .8, -.8).back(2.9, 4.4)
                    .head(3, 4.3),
            // Two slaps on the knees, falls back on one hand with laughter, pushes off and slaps once more.
            new Act(7.6).back(0, .5, .05, 0, 0).nod(0, .5, -.02).look(0, .45, 0)
                    .hand(RIGHT, 0, .52, chest(8.6, 7.6, -7), .8, 0, 0)
                    .hand(LEFT, .04, .56, chest(-8.6, 7.6, -7), -.8, 0, 0).back(.48, .82, .2, 0, 0)
                    .strike(RIGHT, .5, .76, leg(RIGHT, .85, .2, 4.1, 0))
                    .strike(LEFT, .53, .79, leg(LEFT, .85, -.2, 4.1, 0)).beat(BACK, .76, 1.16, 2.5, .03, 0, 0)
                    .beat(HEAD, .76, 1.2, 2.3, .07, 0, 0).back(.85, 1.15, .12, 0, 0)
                    .hand(RIGHT, .86, 1.16, leg(RIGHT, .85, 1, 7.6, -.8))
                    .hand(LEFT, .89, 1.19, leg(LEFT, .85, -1, 7.6, -.8)).back(1.15, 1.4, .22, 0, 0)
                    .strike(RIGHT, 1.15, 1.38, leg(RIGHT, .85, .2, 4.1, 0))
                    .strike(LEFT, 1.18, 1.41, leg(LEFT, .85, -.2, 4.1, 0)).beat(HEAD, 1.38, 1.8, 2.3, .06, 0, 0)
                    .elbow(RIGHT, .75, -.4, .55).elbow(LEFT, -.62, -.7, .35).back(1.6, 2.75, -.5, .2, -.16)
                    .nod(1.65, 2.7, -.6).look(1.8, 2.6, .05).hand(RIGHT, 1.55, 2.35, chest(11, 3.6, .8), .8, .3, 0)
                    .hand(RIGHT, 1.95, 2.72, table(.62, -.008, 1.74))
                    .hand(LEFT, 1.65, 2.65, chest(-1.6, 3.2, -4.3), -1.6, 0, -1.6)
                    .taps(SHOULDERS, 2.75, 3.75, 4, 0, .8, 0).beat(BACK, 2.75, 3.75, 2, .045, .01, 0)
                    .beat(HEAD, 2.8, 3.8, 2, .09, 0, 0).taps(SHOULDERS, 3.95, 4.7, 4, 0, .45, 0)
                    .beat(BACK, 3.95, 4.7, 2, .025, 0, 0).beat(HEAD, 4, 4.75, 2, .05, 0, 0).look(3.5, 4.2, -.14)
                    .back(4.8, 6, .2, 0, 0).nod(4.85, 5.95, .16).look(4.8, 5.6, 0)
                    .hand(RIGHT, 4.95, 5.85, chest(9, 7, -5), 1.8, 0, 0)
                    .strike(RIGHT, 5.83, 6.1, leg(RIGHT, .85, .2, 4.1, 0))
                    .hand(LEFT, 4.9, 6, leg(LEFT, .8, -.3, 4.1, 0), -1, .8, 0).beat(BACK, 6.1, 6.5, 2.5, .03, 0, 0)
                    .beat(HEAD, 6.1, 6.6, 2, .06, 0, 0).back(6.3, 7.4).head(6.3, 7.3)
                    .hand(RIGHT, 6.35, 7.35, null, .3, .6, 0).hand(LEFT, 6.35, 7.35, null, -.3, .6, 0)
                    .sound("cloth", .5, .76, 1.38, 6.1).sound("down", .1, 2.7),
            // Gathers, and up on the knees with both fists in the air.
            new Act(6).calm(.09).back(0, .55, .32, 0, 0).nod(0, .55, .22).look(0, .45, 0).waist(0, .5, 0, -.2, .4)
                    .hand(RIGHT, 0, .6, chest(7.2, 5, -5.8), .8, 0, 0)
                    .hand(LEFT, 0, .6, chest(-7.2, 5, -5.8), -.8, 0, 0).back(.52, 1.3, -.07, 0, 0).nod(.58, 1.35, -.2)
                    .waist(.52, 1.28, 0, 3, -2.5).hand(RIGHT, .54, 1.38, chest(8.6, 19.7, -1.2), 1.2, 0, -2.6)
                    .hand(LEFT, .58, 1.42, chest(-8.6, 19.7, -1.2), -1.2, 0, -2.6).elbow(RIGHT, .6, -.15, -.75)
                    .elbow(LEFT, -.6, -.15, -.75).beat(RIGHT, 1.55, 2.2, 1.54, -.3, -2.8, -.9)
                    .beat(LEFT, 1.55, 2.2, 1.54, .3, -2.8, -.9).beat(WAIST, 1.55, 2.2, 1.54, 0, -.5, 0)
                    .beat(BACK, 1.55, 2.2, 1.54, .04, 0, 0).beat(HEAD, 1.6, 2.25, 1.54, .06, 0, 0)
                    .beat(RIGHT, 2.15, 2.85, 1.43, -.2, -1.6, -.5).beat(LEFT, 2.15, 2.85, 1.43, .2, -1.6, -.5)
                    .beat(WAIST, 2.15, 2.85, 1.43, 0, -.3, 0).beat(BACK, 2.15, 2.85, 1.43, .025, 0, 0)
                    .hand(RIGHT, 3.3, 4.9, null, 1.6, 0, -2.6).hand(LEFT, 3.35, 4.95, null, -1.6, 0, -2.6)
                    .back(3.5, 4.4, .08, 0, 0).waist(3.7, 5.1, 0, 0, 0).back(4.4, 5.6).head(3.6, 5.2),
            // A lazy salute from the temple.
            new Act(5.4).calm(.12).back(.05, .9, -.05, .05, .08).look(.05, .6, 0).nod(.1, .85, .07)
                    .hand(RIGHT, .05, 1.05, head(5.5, 5.3, -3.1), 1.8, 0, -1.6).elbow(RIGHT, .8, -.45, -.35)
                    .nod(1.55, 1.9, .13).nod(1.85, 2.35, -.06).back(1.7, 2.3, .03, .02, .02)
                    .hand(RIGHT, 1.75, 2.35, chest(10.6, 16.6, -6.6), .4, .5, -.4)
                    .beat(RIGHT, 2.35, 3, 1.54, .2, -.45, 0).nod(2.4, 3, .03).look(2.6, 3.2, .1)
                    .hand(RIGHT, 3.05, 4.5, null, 1.4, 0, -1.4).back(3.15, 4.8).head(3.3, 4.7),
            // The fist hits the floor, and up it goes.
            new Act(7).calm(.09).back(.1, 1.15, .54, .3, -.1).nod(0, .55, .1).nod(.55, 1.15, .4).look(0, .6, .14)
                    .hand(RIGHT, .05, .85, chest(10.4, 7.4, -6.6), 1, 0, 0)
                    .strike(RIGHT, .8, 1.12, table(.72, .0, 1.1)).elbow(RIGHT, .8, -.3, .5)
                    .beat(BACK, 1.12, 1.5, 2.6, .03, 0, 0).beat(HEAD, 1.12, 1.55, 2.3, .06, 0, 0)
                    .back(1.6, 2.65, -.08, 0, 0).nod(1.65, 2.7, -.2).look(1.6, 2.4, 0).waist(1.65, 2.7, 0, 2.5, -1.6)
                    .hand(RIGHT, 1.6, 2.75, chest(8.4, 19.6, -1.3), 1.6, 0, -2.4)
                    .beat(RIGHT, 2.9, 3.55, 1.54, -.3, -2.6, -.8).beat(BACK, 2.9, 3.55, 1.54, .035, 0, 0)
                    .beat(WAIST, 2.9, 3.55, 1.54, 0, -.4, 0).beat(HEAD, 2.95, 3.6, 1.54, .06, 0, 0)
                    .beat(RIGHT, 3.5, 4.2, 1.43, -.2, -1.5, -.5).beat(BACK, 3.5, 4.2, 1.43, .02, 0, 0)
                    .beat(WAIST, 3.5, 4.2, 1.43, 0, -.25, 0).hand(RIGHT, 4.5, 6.1, null, 1.6, 0, -2.4).back(4.6, 6.5)
                    .waist(4.7, 6.2, 0, 0, 0).head(4.7, 6.4).sound("down", .24, 1.12));

    private static final List<Act> LOSSES = List.of(
            // Turns away even further and waves it off.
            new Act(6.6).calm(.07).nod(0, .45, .2).back(.2, 1.5, .03, .03, .82).look(.1, .6, -.5)
                    .look(.6, 1.5, -1.32).nod(.5, 1.3, .1).hand(RIGHT, .1, 1, chest(5.6, 12.8, -8.6), 1, 0, -.8)
                    .elbow(RIGHT, .55, -.8, .25).hand(RIGHT, 1.02, 1.56, chest(11.4, 8.4, -6.2), .4, 1.2, -.6)
                    .hand(RIGHT, 1.56, 2.14, chest(7.4, 10.8, -8), 0, .5, -.6)
                    .hand(RIGHT, 2.14, 2.66, chest(10.4, 7.4, -6.6), .3, .8, -.4)
                    .beat(HEAD, 1.1, 2.6, 1.33, .04, .06, 0)
                    .hand(RIGHT, 2.75, 4.1, leg(RIGHT, .62, 1.5, 4.6, .8), 2.2, 2, 1.8).shrug(2.9, 3.6, 1.3)
                    .shrug(3.7, 4.3, -.3).shrug(4.6, 5.3, 0).beat(BACK, 2.95, 4.3, .74, -.05, 0, 0).nod(3.6, 4.3, .26)
                    .hand(LEFT, .3, 1.7, leg(LEFT, .68, -1.3, 4.6, .6), -.5, .8, 0)
                    .hand(LEFT, 4.8, 6.3, null, -.5, .8, 0).hand(RIGHT, 4.7, 6.3, null, 1.8, 2.2, .6).back(4.7, 6.3)
                    .head(4.8, 6.2),
            // The leg stops, they slide down and look at the ceiling.
            new Act(5.9).nod(0, .35, .16).shrug(.1, .6, 1).back(.35, 1.9, -.44, 0, 0).nod(.5, 1.9, -.58)
                    .look(.2, .9, .06).waist(.45, 1.9, 0, -.1, -2.4).shrug(.9, 1.7, -.4)
                    .foot(LEFT, .2, 1.4, .3, -1, 1.2).hand(RIGHT, .45, 1.95, chest(7.6, .3, 1), 1.2, .4, 0)
                    .hand(LEFT, .6, 2.1, chest(-7.6, .3, 1), -1.2, .4, 0).beat(RIGHT, 1.9, 2.9, 1, 0, 0, .5)
                    .beat(LEFT, 1.95, 2.95, 1, 0, 0, .5).shrug(2.3, 2.9, 1.3).shrug(3, 3.5, -.4)
                    .beat(BACK, 2.3, 3.6, .77, -.04, 0, 0).look(3, 3.7, -.2).shrug(4, 4.8, 0).back(4, 5.5)
                    .waist(4, 5.4, 0, 0, 0).head(4.1, 5.5).foot(LEFT, 4.2, 5.4, 0, 0, 0)
                    .hand(RIGHT, 4.1, 5.5, null, .8, .5, 0).hand(LEFT, 4.2, 5.6, null, -.8, .5, 0),
            // Puts the forearms on the table, the fists together, and lowers the forehead onto them.
            new Act(6.4).nod(0, .45, .24).back(0, .6, .28, 0, 0).look(.2, 1, 0)
                    .hand(LEFT, .1, 1.15, table(-.112, .182, .47), -.5, 1.2, 0)
                    .hand(RIGHT, .25, 1.3, table(.112, .182, .45), .5, 1.2, 0).elbow(RIGHT, .85, -.3, -.45)
                    .elbow(LEFT, -.85, -.3, -.45).back(.7, 2.3, .56, 0, 0).nod(.85, 2.4, .82).shrug(2.6, 3.2, 1.1)
                    .shrug(3.25, 3.9, -.2).beat(BACK, 2.6, 3.9, .77, -.03, 0, 0).look(3.1, 3.8, .1).shrug(4.3, 5, 0)
                    .look(4.1, 4.8, 0).back(4.2, 5.8).nod(4.2, 5.2, .35).head(5, 6.1)
                    .hand(RIGHT, 4.75, 5.9, null, .4, 1, 0).hand(LEFT, 4.9, 6.05, null, -.4, 1, 0),
            // Finds a place for the elbow, lets the cheek down on the fist and taps the table with the other hand.
            new Act(6.8).calm(.13).nod(0, .45, .2).back(.15, 1.5, .46, .12, 0).nod(.5, 1.3, .16).look(.1, 1, -.06)
                    .hand(RIGHT, .1, 1.35, chest(6.3, 12.6, -6.4), 1, .5, 0).hand(RIGHT, 1, 2, head(5.9, 1.5, -2.6))
                    .prop(RIGHT, air(.37, .182, .8)).hand(LEFT, .3, 1.3, table(-.22, .182, .8), 0, .5, 0)
                    .back(1.3, 2.3, .5, .15, 0).nod(1.4, 2.3, .25).look(1.5, 2.3, -.1)
                    .taps(LEFT, 2.5, 3.36, 3.5, 0, .7, .1).taps(LEFT, 3.8, 4.37, 3.5, 0, .6, .1).look(2.9, 3.6, .04)
                    .look(4, 4.6, -.12).beat(BACK, 2.6, 4.2, .625, -.018, 0, 0).hand(RIGHT, 4.9, 6.3, null, 1, .6, -.8)
                    .hand(LEFT, 5.1, 6.1, null, 0, .4, 0).back(4.95, 6.5).head(5, 6.4)
                    .sound("down", .11, 2.79, 3.07, 3.36, 4.09, 4.37),
            // Elbows on the knees, the head hangs.
            new Act(5.9).calm(.17).nod(0, .4, .36).shrug(0, .5, .9).shrug(.7, 1.5, -.5).back(.3, 1.8, .6, 0, 0)
                    .nod(.5, 1.9, .84).look(.1, .8, 0).hand(RIGHT, .2, 1.9, leg(RIGHT, 1, -1.4, 4, -3.2), .8, .8, -.5)
                    .hand(LEFT, .28, 1.98, leg(LEFT, 1, 1.4, 4, -3.2), -.8, .8, -.5).elbow(RIGHT, .85, -.35, .4)
                    .elbow(LEFT, -.85, -.35, .4).shrug(2.5, 3.1, .9).shrug(3.15, 3.7, -.5)
                    .beat(BACK, 2.5, 3.8, .77, -.05, 0, 0).beat(HEAD, 1.9, 2.9, 1, 0, .16, 0)
                    .beat(HEAD, 2.4, 3.4, 1, 0, -.16, 0).shrug(4, 4.8, 0).back(4, 5.7).head(4, 5.6)
                    .hand(RIGHT, 4, 5.65, null, .8, .8, -.5).hand(LEFT, 4.06, 5.71, null, -.8, .8, -.5),
            // Both palms on the thighs, a slow bow to the other one.
            new Act(5.5).look(0, .5, 0).nod(0, .5, .1).back(.05, .7, -.03, 0, 0).shrug(.1, .7, .7)
                    .shrug(.8, 1.5, -.2).calm(.12).hand(RIGHT, .05, 1, leg(RIGHT, .82, 1.9, 4, -.3), .6, .5, 0)
                    .hand(LEFT, .1, 1.05, leg(LEFT, .82, -1.9, 4, -.3), -.6, .5, 0).elbow(RIGHT, .9, -.4, .15)
                    .elbow(LEFT, -.9, -.4, .15).beat(BACK, 2.25, 3.05, 1.25, -.03, 0, 0)
                    .beat(HEAD, 2.3, 3.05, 1.25, .04, 0, 0).back(.85, 2.25, .68, 0, 0).nod(.85, 2.25, .78)
                    .waist(.85, 2.25, 0, .1, .7).back(3, 4.4, -.01, 0, 0).nod(3.05, 4.4, .1).waist(3, 4.4, 0, 0, 0)
                    .shrug(3.4, 4.4, 0).back(4.4, 5.3).head(4.5, 5.3).hand(RIGHT, 4.2, 5.1, null, .3, .5, 0)
                    .hand(LEFT, 4.25, 5.15, null, -.3, .5, 0),
            // Forehead to the knee, a palm on the back of the head.
            new Act(7.2).calm(.13).nod(0, .5, .3).back(.2, 2, .6, .1, -.16).nod(.5, 2.1, .76).look(.2, 1.3, .2)
                    .hand(RIGHT, .1, 1.6, leg(RIGHT, .55, 3.8, .4, -3.3), 2.4, .8, -.4)
                    .hand(LEFT, .3, 1.7, chest(-12, 14.6, -2.6), -.8, 0, -1.4)
                    .hand(LEFT, .85, 2.35, head(-5, 3.6, 2.6), -1.6, 0, .6).elbow(LEFT, -.85, -.1, -.55)
                    .shrug(2.7, 3.3, 1).shrug(3.35, 4, -.2).beat(BACK, 2.7, 4, .77, -.045, 0, 0).shrug(4.4, 5, 0)
                    .hand(LEFT, 4.3, 5.8, chest(-13, 13.2, -3.2), -2.8, 0, 1.2)
                    .hand(LEFT, 4.95, 6.6, null, -.8, 0, -1.4).back(4.5, 6.5).head(4.5, 6.4)
                    .hand(RIGHT, 4.9, 6.3, null, 1.4, .4, 0),
            // Strikes the own knee and looks away.
            new Act(6.4).calm(.13).back(0, .6, .02, .02, -.04).nod(0, .6, .2).look(0, .55, .08)
                    .hand(RIGHT, 0, .72, chest(8.8, 9.4, -7), 1, 0, 0).back(.6, 1, .17, .04, 0).nod(.65, 1.02, .36)
                    .strike(RIGHT, .68, .98, leg(RIGHT, .9, .2, 4.1, -.2)).elbow(RIGHT, .8, -.5, .1)
                    .beat(BACK, .98, 1.35, 2.7, .03, 0, 0).beat(HEAD, .98, 1.4, 2.4, .06, 0, 0)
                    .back(1.6, 2.5, .1, .03, .2).look(1.55, 2.4, -1).nod(1.6, 2.4, .14).shrug(2.6, 3.3, 1.3)
                    .shrug(3.35, 4.1, -.3).beat(BACK, 2.6, 4.1, .67, -.05, 0, 0).nod(3.3, 4.1, .26).shrug(4.4, 5.2, 0)
                    .hand(RIGHT, 4.3, 5.8, null, .6, 1.5, -.4).back(4.4, 6).head(4.4, 5.9).sound("cloth", .5, .98));

    private Acts() {
    }

    private static int number(Sitting way) {
        // The same way with the pouch somewhere else has the same hands.
        for (int i = 0; i < WAYS.size(); i++) if (WAYS.get(i).idle() == way.idle()) return i;
        throw new IllegalArgumentException("Nobody sits like this");
    }

    static Act wins(Sitting way) {
        return WINS.get(number(way));
    }

    static Act loses(Sitting way) {
        return LOSSES.get(number(way));
    }

    // --- a throw in which nothing scores ---

    /** Much is lost: freezes and then seizes the head. */
    static final Act DESPAIR = despair();
    /** Quite something is lost: a palm on the forehead. */
    static final Act BROW = new Act(4.8).calm(.11).back(.05, .8, .16, .03, 0).nod(.05, .7, .28).look(0, .6, 0)
            .hand(RIGHT, .3, 1.4, head(.8, 5.2, -6.7), .9, .6, -1.8).elbow(RIGHT, .6, -.8, 0).shrug(.2, .9, .6)
            .back(1.1, 2, .24, .03, 0).nod(1.1, 2, .5).shrug(1.5, 2.3, -.2).beat(HEAD, 1.7, 2.9, 1.25, 0, .12, 0)
            .shrug(2.8, 3.6, 0).hand(RIGHT, 2.9, 4.3, null, .9, 1, -1.3).back(3, 4.6).head(3, 4.5);
    /** Little is lost: makes a face and breathes out. */
    static final Act WINCE = new Act(3).look(0, .6, -.22).nod(0, .55, .26).shrug(.05, .6, 1.2).beat(HEAD, .5, 1.3, 1.25, 0, .1, 0)
            .shrug(.9, 1.8, -.4).beat(BACK, .9, 2.3, .72, .05, 0, 0).shrug(2, 2.8, 0).head(1.7, 2.8);
    /** Across from somebody who has lost much: a smile behind the hand. */
    static final Act SMILE = smile();
    /** Across from somebody who has lost little: sits back for a moment. */
    static final Act EASE = new Act(3.6).beat(BACK, .1, 3.5, .295, -.12, .03, 0).beat(HEAD, .1, 3.5, .295, -.08, .05, 0)
            .shrug(.3, 1, .5).shrug(1.1, 2, -.2).shrug(2.4, 3.3, 0);

    // --- a good throw ---

    /** A very good one: pulls the fist down. */
    static final Act YES = yes();
    /** A good one: nods. */
    static final Act NOD = new Act(2.1).beat(HEAD, .1, 1.4, 1.54, .17, 0, 0).beat(BACK, .1, 2, .53, .03, 0, 0);
    /** Across from a very good one: leans towards the dice and scratches the back of the head. */
    static final Act PUZZLED = puzzled();
    /** Across from a good one: has a look at the dice. */
    static final Act PEEK = new Act(3.4).beat(BACK, .1, 3.3, .3125, .12, 0, .03).beat(HEAD, .1, 3.3, .3125, .2, 0, 0);

    // --- all six dice may be thrown again ---

    /** So long the hands are rubbed before they take the dice. */
    static final float RUBBED = 2.1f;
    /** Rubs the hands. */
    static final Act RUB = new Act(3.4).calm(.1).back(0, .8, .28, 0, 0).nod(0, .75, .3).look(0, .6, .05)
            .hand(RIGHT, .1, .95, chest(2.15, 11, -8.4), .3, 1, -.8).hand(LEFT, .1, .95, chest(-2.15, 11, -8.4), -.3, 1, -.8)
            .elbow(RIGHT, .5, -.86, .15).elbow(LEFT, -.5, -.86, .15).beat(RIGHT, .95, 2.1, 1.75, 0, .4, -1.7)
            .beat(LEFT, .95, 2.1, 1.75, 0, -.4, 1.7).beat(BACK, .95, 2.1, .9, .025, 0, 0).hand(RIGHT, 2.1, 3.2, null, .3, 1, -.6)
            .hand(LEFT, 2.15, 3.25, null, -.3, 1, -.6).back(2.1, 3.3).head(2.1, 3.2).sound("cloth", .25, 1.1, 1.39, 1.67, 1.96);

    /** Across from that: sits up and watches the cup, which is taken, shaken and thrown at these moments. */
    static Act watch(float taken, float shaken, float thrown) {
        return new Act(thrown + 1.4).beat(BACK, .3, thrown + 1.2, 1 / (thrown + .9), -.11, 0, 0).nod(.3, 1.1, .12)
                .look(.3, 1.1, 0).look(taken, taken + .7, -.34).look(shaken - .5, shaken + .3, 0)
                .nod(shaken - .5, shaken + .3, .02)
                .beat(HEAD, shaken + .3, thrown, .87, -.07, 0, 0).nod(thrown, thrown + .6, .2)
                .head(thrown + .6, thrown + 1.4);
    }

    /** A throw that decides the match: nobody breathes until the dice lie. The cup comes down and is lifted at these moments. */
    static Act breathless(float down, float lifted) {
        float lies = lifted + 1.7f;
        return new Act(lies + 1.7).calm(.1).look(down - .6, down + .1, 0).nod(down - .6, down + .3, .3)
                .back(down - .6, down + .4, .26, 0, 0).shrug(down, down + .5, 1).back(lifted, lifted + .7, .3, 0, 0)
                .nod(lifted, lifted + .6, .42).shrug(lies, lies + .7, -.5).shrug(lies + .8, lies + 1.6, 0)
                .back(lies + .2, lies + 1.6).head(lies + .2, lies + 1.6);
    }

    /** The same for the one whose hand is on the cup. */
    static Act holdsOn(float down, float lifted) {
        return new Act(lifted + 1.9).nod(down, down + .5, .5).look(down, down + .5, -.1).shrug(down, down + .5, .9)
                .shrug(lifted, lifted + .8, -.3).shrug(lifted + 1, lifted + 1.8, 0).head(lifted + .9, lifted + 1.8);
    }

    /** All of these that take a hand and may be seen during a match. */
    static List<Act> handy(Sitting way) {
        return List.of(DESPAIR, BROW, SMILE, YES, PUZZLED, RUB, wins(way), loses(way));
    }

    private static Act despair() {
        return new Act(6.6).calm(.09).back(0, .5, .18, 0, 0).nod(0, .48, .34).look(0, .45, .05)
                .hand(RIGHT, 0, .52, chest(6.2, 8.6, -7.2), .3, .8, 0)
                .hand(LEFT, .03, .55, chest(-6.2, 8.6, -7.2), -.3, .8, 0)
                .hand(RIGHT, 1.1, 2, head(5.9, 5.2, -.6), 2, 0, -1.8)
                .hand(LEFT, 1.16, 2.06, head(-5.9, 5.2, -.6), -2, 0, -1.8).elbow(RIGHT, .85, -.1, -.5)
                .elbow(LEFT, -.85, -.1, -.5).shrug(.1, .55, 1).back(1.1, 2, -.12, 0, 0).nod(1.15, 2.05, -.26)
                .back(2.5, 3.6, .3, 0, 0).nod(2.55, 3.6, .58).shrug(2.6, 3.5, 0).beat(HEAD, 3.7, 4.9, 1.25, 0, .15, 0)
                .shrug(3.7, 4.3, .8).shrug(4.35, 5, 0).hand(RIGHT, 4.9, 6.15, null, 1.8, 0, -1.6)
                .hand(LEFT, 4.96, 6.21, null, -1.8, 0, -1.6).back(4.9, 6.3).head(5, 6.3);
    }

    private static Act smile() {
        return new Act(6.6).calm(.11).back(.5, 1.5, .12, 0, .1).look(.1, .7, 0).nod(.1, .8, .05)
                .hand(RIGHT, .6, 1.75, head(.3, 1.3, -6.1), .8, .8, -1.6).elbow(RIGHT, .6, -.8, 0)
                .beat(SHOULDERS, 2, 3, 2, 0, .45, 0).beat(BACK, 2, 3, 2, .025, 0, 0)
                .beat(HEAD, 2.05, 3.05, 2, .045, 0, 0).look(2.3, 3.1, .45).beat(SHOULDERS, 3.3, 4, 2.1, 0, .25, 0)
                .beat(BACK, 3.3, 4, 2.1, .014, 0, 0).beat(HEAD, 3.35, 4.05, 2.1, .025, 0, 0).look(3.8, 4.6, 0)
                .hand(RIGHT, 4.7, 5.95, null, .8, 1.2, -1.2).back(4.8, 6.2).head(4.8, 6.1);
    }

    private static Act yes() {
        return new Act(5.6).calm(.1).back(0, .7, .1, 0, 0).nod(0, .55, .4).look(0, .5, .05)
                .back(.75, 1.4, -.04, .04, -.12).nod(.8, 1.4, -.04)
                .hand(RIGHT, .15, 1.2, chest(6.8, 13.8, -8.6), .8, 0, -.8)
                .hand(RIGHT, 1.45, 1.87, chest(7.6, 8.8, -6.2), .2, .3, 0).elbow(RIGHT, .45, -.85, .35)
                .shrug(1.4, 1.95, .6).shrug(2.6, 3.4, 0).back(1.45, 1.98, .1, .06, -.22).nod(1.45, 2, .12)
                .nod(2, 2.6, -.02).beat(HEAD, 2.6, 3.7, 1.8, .09, 0, 0).hand(RIGHT, 3.8, 5.05, null, .8, .6, -.8)
                .back(3.8, 5.2).head(3.9, 5.2);
    }

    private static Act puzzled() {
        return new Act(6.6).calm(.13).back(.3, 1.6, .44, 0, -.05).nod(.4, 1.5, .4).look(.3, 1.1, .1)
                .hand(LEFT, .4, 1.75, chest(-12.4, 14.4, -2.6), -.9, 0, -1.4)
                .hand(LEFT, .95, 2.35, head(-5.1, 3, 2.4), -1.6, 0, .6).elbow(LEFT, -.85, -.1, -.55)
                .beat(LEFT, 2.45, 3.95, 2, .15, .9, 0).shrug(1.8, 2.5, .5).look(2.9, 3.6, -.06).shrug(4.1, 4.9, 0)
                .hand(LEFT, 4.05, 5.4, chest(-13, 13.2, -3.2), -2.6, 0, 1.1)
                .hand(LEFT, 4.65, 6.15, null, -.9, .4, -1.4).back(4.3, 6).head(4.4, 6);
    }
}
