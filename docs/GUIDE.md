# Farkle: the guide

Everything that would make the [README](../README.md) too long. [По-русски](GUIDE.ru.md)

## Keys at the table

| Key | What it does |
|---|---|
| Left-click a die | Picks it or puts it back |
| E | Sets the picked dice aside and throws the rest |
| Hold Q | Scores your points and passes the turn. With nothing picked, only the dice set aside before count |
| T | Opens the rules |
| Hold Esc | Gives up and leaves the table |
| F or Esc after a match | A new match, or up from the table |

The menu takes the mouse, W/S and A/D or the arrow keys, Enter and Esc. O opens the settings, T the rules. The rules also open by themselves before your first match.

## The pouch

**In your hand**

- **Right-click** lifts it to your eyes. Scroll takes out one die after the other, dragging turns it, Shift shows its odds, Esc ties the pouch up again. Others see you do that.
- **Shift + right-click** puts one die from your other hand into it. With that hand empty, it gives you the die that was added last. With another pouch in it, all its dice are poured over.
- Every pouch keeps its own dice, also when it lies on the ground.

**At the table**

- The game takes the pouch you wear, then one in your hands, also when it is empty. Without those it takes the first pouch with dice in it from the inventory.
- **Left-click** takes a die into your six or gives it back. **Right-click** lifts it for a closer look; drag to turn it, right-click or Esc to put it down.
- **Shift** shows the odds, **Enter** begins, **Esc** goes back to the menu.

## The odds of every die

| Die | <img src="images/die-1.svg" alt="1" width="24"> | <img src="images/die-2.svg" alt="2" width="24"> | <img src="images/die-3.svg" alt="3" width="24"> | <img src="images/die-4.svg" alt="4" width="24"> | <img src="images/die-5.svg" alt="5" width="24"> | <img src="images/die-6.svg" alt="6" width="24"> |
|---|---:|---:|---:|---:|---:|---:|
| Ordinary | 16.7% | 16.7% | 16.7% | 16.7% | 16.7% | 16.7% |
| Even | 6.7% | 26.7% | 6.7% | 26.7% | 6.7% | 26.7% |
| Odd | 26.7% | 6.7% | 26.7% | 6.7% | 26.7% | 6.7% |
| Lucky | 27.3% | 4.5% | 9.1% | 13.6% | 18.2% | 27.3% |
| Favourable | 33.3% | — | 5.6% | 5.6% | 33.3% | 22.2% |
| Pie | 46.2% | 7.7% | 23.1% | 23.1% | — | — |
| Weighted | 66.7% | 6.7% | 6.7% | 6.7% | 6.7% | 6.7% |

## Opponents

| Skill | | Temper | |
|---|---|---|---|
| **Novice** | Is glad of every small gain | **Cautious** | Guards what it has |
| **Regular** | Watches how many dice are left | **Balanced** | Weighs risk against reward |
| **Expert** | Knows the odds of every throw | **Bold** | Goes for more |

Whoever sits across from you shows what they think of the dice: they pull down a fist, scratch their head, hide a smile, and in the end they celebrate or take it with dignity. The more points and emeralds are at stake, the stronger it gets, and bold ones show more of it than cautious ones.

The table remembers the match. Leave the game in the middle of a turn, come back a week later, and everything lies where you left it.

Between two people the clock is running: **20 seconds** for a decision, or the turn passes and its points are lost; **one minute** to come back to the table while the other one is still sitting there. A bot or a neighbour does not hurry you. Break the table, and the match is over without a winner.

## Stakes

| Against | Emeralds | A special die |
|---|---|---|
| **Another player** | up to 64 | one from each pouch, if you like |
| **A novice** | up to 4 | — |
| **A regular** | up to 16 | — |
| **An expert** | up to 32 | one time in ten they add one of their own when they lose |

Those who live nearby play for emeralds once a day. The weighted die they never give away: it lies in ancient cities only.

Whoever gives up, or does not come back in time, has lost the stake. Break the table, and everybody gets back what is theirs.

## The board

- It covers two blocks by two, and each quarter needs a full, flat block below.
- **Shift + right-click** puts it on barrels. Without Shift you open the barrel.
- **Right-click** begins a match. **Shift + right-click** with empty hands takes the board back.
- Take away what it lies on, and it drops as an item.

## For map makers

- **An invitation in a dialog.** Give a dialog button of Easy NPC a *Custom Action* and write `farkle:play`. It opens the nearest table with this character as the opponent.
- **A skill and a temper of your choice.** Scoreboard tags set them: `farkle.easy`, `farkle.normal`, `farkle.hard` and `farkle.cautious`, `farkle.balanced`, `farkle.bold`. For example `/tag @e[type=easy_npc:humanoid,limit=1,sort=nearest] add farkle.hard`. Somebody with `farkle.none` is never asked.
- **More players.** The entity type tag `farkle:dice_players` lists who can sit at a table. A data pack can add others that have the body of a player.

## Settings

Press **O** in the menu of a match, or open them from the list of mods: with [Mod Menu](https://modrinth.com/mod/modmenu) on Fabric, with the Config button on NeoForge. They are kept in `config/farkle.json`.

| Look and sound | |
|---|---|
| Size of menus and hints | Small, normal or large, the same on every screen |
| Volume of the table | From silence to full |
| Keys during a match | The list of actions beside the board |
| The view follows a throw | The camera bends a little with the cup |
| Gestures | Everybody celebrates, despairs and wonders at the throws, your own hands too |
| Rules before the first match | They open by themselves |
| Remember the last match | The menu opens with your last choice |

| Rules of the world | At first |
|---|---|
| Time for a decision between two people | 20 seconds |
| Wait for one who left | 1 minute |
| Locals sit down to play | Yes |
| How far an invitation is heard | 10 blocks |
| Special dice in chests | Usual |
| Matches for emeralds and dice | Yes |

The rules of a world belong to its server.

## Texture packs

- **Farkle: 32×32 textures** has finer wood, leather and bone.
- **Farkle: 8×8 textures** has cups and pouches with pixels twice as large. Its dice have nine by nine, so that the pip in the middle really is in the middle.

## Versions

The current versions of Easy NPC and MCA Reborn ask for a newer NeoForge than my mod does: they do not start on 21.1.80, but they do on 21.1.268.

Update the server and all players together. In Creative mode everything is in the tab of functional blocks, or use `/give @s farkle:dice_table`, `farkle:dice_board`, `farkle:dice_pouch`, `farkle:lucky_die`.

## Building and testing

Point `JAVA_HOME` at JDK 21 and run in PowerShell:

```powershell
git clone https://github.com/Tapacywka/farkle-minecraft.git
cd farkle-minecraft
.\gradlew.bat build
```

The files for the game are in `fabric/build/libs` and `neoforge/build/libs`, without `-sources` or `-javadoc` in their names.

| Command | What it checks |
|---|---|
| `.\gradlew.bat :common:test` | Rules, dice, hands, models, textures, languages |
| `.\gradlew.bat :fabric:runGametest` | Whole matches on a Minecraft test server |

What both loaders share is in `common`, the rest in `fabric` and `neoforge`.

## How dice and hands move

The server throws the dice and checks every move. The players only receive the faces and a seed, and from the seed every client works out the same tumble.

`DiceMotion` does that before the throw is shown: one position and one turn for every millisecond. `DieHull` finds out whether two dice touch, whatever way they are turned, and they pass on their speed. A die that is set aside can be nudged, but it returns to its place. At the end each one tips over its nearest edge, and the number of the server comes to lie on top.

Hands never let go of a moment. `OwnArms` begins every movement of your arms where the last one has brought them, `Poise` does the same for those across the table and gives their backs some weight, and `Grip` keeps every fist outside of the cup and the pouch it holds.

`Sitting` holds the eight ways to sit, `SitDown` knows how to get there on two feet, and `Anatomy` knows how far each joint may turn. `Elbow` looks for a place for every elbow, and `Idle` lets those who wait look around. `LimbHalves` cuts an arm or a leg in two at the joint, as if there were a hinge between two blocks, so no pixel of a skin or of an armour is ever stretched.

What people feel lies on top of all that. `Acts` lists the gestures in the small language of `Act`, and `Acting` plays them with the weight of a real back, head and hand. `ElbowPath` finds the way of both elbows through a whole gesture in advance, so that they never have to hurry. `Feelings` knows who shows what, and lets go as soon as a hand is needed for the dice: it goes there straight from the gesture. The hands of the viewer have gestures of their own in `OwnGesture`, which stay before the eyes. `Feelings.decides` tells whether a throw may win the match; then the cup stays on the dice for `CupCycle.HELD` longer.

The sounds follow the same clock, so a knock is heard when a die hits the wood.

## Models and textures

<p align="center">
  <img src="images/things.png" alt="The models of the mod: a die, the cup, the pouch tied, loose and open, and the stool" width="100%">
</p>

Everything is an ordinary JSON model made of boxes and can be opened in Blockbench as it is.

| Files | What they are |
|---|---|
| `models/block/dice_table_0…3` | The four quarters of the table |
| `models/block/dice_board_0…3` | Those of the board on the table |
| `models/block/dice_board_ground_0…3` | Those of the board on its own |
| `models/item/` | Seven dice, the stool, five cups, and five pouches: tied, loose and open |

A face as large as a block has 16 by 16 pixels, like those of the game. A die has a texture for each of its faces, the cup, the pouch and the stool have one of 32 by 32 each, and what no face shows is transparent. The same textures with pixels half as large are in `resourcepacks/32x`, and cups, pouches and dice with larger ones in `resourcepacks/8x`: the packs that players can turn on.

## Sounds

They are cut from field recordings on Freesound, all under [CC0](https://creativecommons.org/publicdomain/zero/1.0/):

- the cup and the dice in it: [Dice Cup, Breviceps](https://freesound.org/people/Breviceps/sounds/466141/);
- dice on wood: [Dice.wav, MellowAudio](https://freesound.org/people/MellowAudio/sounds/591487/);
- leather: [Leather, Vendarro](https://freesound.org/people/Vendarro/sounds/399540/).

## Trailers and their music

**[Farkle 0.4.0: never play with strangers](https://www.youtube.com/watch?v=6e9jhJzUbt8)**, also [in Russian](https://www.youtube.com/watch?v=7Eli-hSp3-0). It is filmed in the game without a shader pack; the light, the haze and the depth of field are added for the film. The inn, the road and the places with the chests are little sets that I built for the camera, and the throws are picked; the places, the odds and the rules are the real ones.

Its music is co-authored by **Elysium**: [Journey](https://youtu.be/3TTnf07j-9E), with [@HanselsCanvas](https://www.youtube.com/@HanselsCanvas), after [this theme](https://www.youtube.com/watch?v=p8t6q-wVwYg).

The armour, the weapons and the way people move in it are the work of others, and I am grateful for it: Archers, Rogues & Warriors, Paladins & Priests and Better Combat by Daedelus, Berserker by Fichte, Jacaranda by Tixul and Godku, Entity Model Features and Entity Texture Features by Traben, and the resource packs Fresh Animations, its extensions and Just Expressions by FreshLX. Farkle needs none of them.

The trailer of 0.3.0, **[the vanilla-like update](https://www.youtube.com/watch?v=TRgAJp2RwEg)**, is about stakes, new textures and eight poses. Its music is co-authored by **Elysium**: [Wynncraft OST - Luxury of the Cease-Fire (Instrumental Remix)](https://www.youtube.com/watch?v=21auTVZU_XM). The original theme is part of the [soundtrack of Wynncraft](https://www.youtube.com/watch?v=AaKzpBH65FE).

The trailer of 0.2.0, **[One throw, seven places](https://www.youtube.com/watch?v=xYM1YJFppdI)**, travels with the board from a cherry grove to the End. Its music is co-authored by Elysium, too: [Wynncraft OST - Adventure (Instrumental Remix)](https://youtu.be/ZrwvRogDLzE), after “Adventure (Emerald Trail)” by Salted.

The licence of the mod does not cover the music.
