# Changelog

All notable changes to Farkle are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). Each release file is built for one game and loader, named
in the build metadata after the version: `0.5.0+mc1.21.1-fabric` is version 0.5.0 for Minecraft 1.21.1 on Fabric.

## [Unreleased]

### Added
- **Files for Minecraft 26.1 to 26.4.1**, on Fabric and NeoForge: one for 26.1, 26.1.1 and 26.1.2, one for 26.2, one for 26.3,
  and one for 26.4 and 26.4.1.
- On these games the slot for the pouch comes from Trinkets Updated, on both loaders, or from Curios on NeoForge.
- Whoever wins because the other one has given up or has not come back is glad about that as well, and everybody around sees it.

### Changed
- The emeralds on the table are cut stones now, each lying on the board or on the ones below it.
- Whoever looks at a table or a board sees the outline of all of it, not only of the quarter they look at.
- An elbow or a knee that is bent further than a right angle ends blunt, like a block, and no longer in a wedge.

### Fixed
- Somebody of this world who stays for another match had a second cup in front of them while they still put the dice of the
  last one away, and the dice went into the cup without their hands.
- The emeralds at stake flickered where they lay upon each other.
- Your own right arm went through your cup on its way to the dice.
- Whoever sits bent over the table no longer has an elbow in their cup.
- The arm of the other one goes around their cup as well when they pick dice, and lies on a die that is right beside it.
- Your own arms got longer and shorter at the pouch, and the pixels of their skin with them. They are stiff now.

## [0.5.0] - 2027-01-01

### Added
- **People at a table show what they feel.** In each of the eight ways to sit there is a gesture of its own for the winner
  and another one for the loser: they slap the table, put their hands behind the head, jump up with both fists in the air,
  bow to the other one or hide their face.
- **FARKLE hurts.** With little to lose people make a face, with more they put a palm on the forehead, and with a fortune
  gone they freeze and seize their head. The one across smiles behind a hand.
- After a very good throw a fist is pulled down, and the one across scratches their head. A good one is worth a nod.
- **HOT DICE**: people rub their hands and shake the cup for longer, while the other one watches it.
- **Your own hands** do the same in first person: a fist goes up after a great throw, comes down on the table after a FARKLE,
  and both of them celebrate a victory. A click on a die counts at once.
- **The throw that decides the match.** When little is missing and a lot is at risk, the cup stays on the dice for a moment
  longer, and nobody moves until it is lifted.
- A hand goes from the cup to a gesture and from there straight to the dice, without lying down in between.
- How much they show depends on the points, the goal of the match, the stake, and the temper of those who live in the world.
- Palms and fists are heard when they come down, and so are hands that are rubbed.
- A setting that turns the gestures off.

## [0.4.0] - 2026-12-28

### Added
- **Four sets of a pouch and a cup**: forest, ocean, nether and end. The cup at the table is of the same make as the pouch
  that is used, and everybody around sees it. The pouches lie empty in chests: in 15% of those in woodland mansions, and in
  10% of those in big ocean ruins, nether fortresses and end cities. The setting for special dice in chests counts for them
  too.
- Sneak and use a pouch with another one in the other hand to pour the dice over.
- **A slot for the pouch** with Trinkets, Curios or Accessories; none of them is required. The table takes the pouch that is
  worn before any other one, and it hangs on the belt where everybody can see it. Curios and Accessories can hide it, and
  with Accessories a pouch in the slot for looks is seen in its place, on the belt and at the table.
- The pouch has a place at the table: it hangs on a peg of the stool, stands on the floor beside the board, or on a chair
  beside its owner. They bring it there as they sit down, take it from there to choose their dice and take it along again.
- **Textures of 8×8**: a second built-in resource pack for those who like large pixels. Cups and pouches have them twice as
  large, and a die has 9×9 of them on each side, so that its pips are exactly in the middle. The table, the board and the
  stool stay as they are. The pack is off at first; turn on “Farkle: 8×8 textures” among the resource packs of the game.
- Whoever was not there when a match with another player ended reads in the chat who has won and what has become of the
  stake. Players who have left the server read it when they are back.

### Changed
- **Nobody slides to the table any more.** People walk up to the side of their stool, lean on something, bring their weight
  over and put one foot after the other in its place. They leave to the same side. Each of the eight ways to sit has its
  own way to sit down and to get up, also at a board on the floor. When there is a wall on one side they take the other one.
- With stairs or blocks in place of a stool people walk around them, sit down at the end and move up to their place.
- People of other mods walk up to the side of their stool, or to the end of a bench, instead of standing where it will be.
  In the end they get up before they go about their business.
- **Other people take their time**: they open and pack their pouch, exchange dice, move stakes, pick dice and set the cup
  aside at the pace of real people. A match begins when everybody is on their seat, also when you look elsewhere. Your own
  hands are as quick as before.
- Your own view takes two steps to the table instead of flying there. The setting “The view follows a throw” turns
  that off, too.
- The table takes the pouch in the hand, also when it is empty. Only without one it looks for a pouch with dice in the
  inventory.
- The pouch is smaller in the inventory, so that it fits into its slot.
- The icon in the list of mods shows a die with the new textures.

### Fixed
- At a table the cuff of a sleeve or the edge of a boot no longer shows as a stripe on a sharply bent elbow or knee.
- The elbows of people at a table no longer tremble when they touch its edge.
- Armour of other mods no longer shows thin lines at a bent knee or elbow.
- With Entity Model Features and a resource pack that animates players, such as Fresh Animations: Player Extension, people at
  a table keep sitting, and so does their armour.
- The board and the table have pixels of one size everywhere: the rails and the foot of the board showed halves of them.

## [0.3.0] - 2026-12-26

### Added
- **Stakes**: play for emeralds against another player, people of Easy NPC and villagers of MCA Reborn. Both stakes lie
  on the table where everybody can see them. In the end the loser pushes theirs to the middle, and the winner draws
  everything in. Two people can add a special die each.
- Those who live in the world play for up to 4, 16 or 32 emeralds, depending on their skill, and once a day. A master who
  loses sometimes adds a special die.
- Whoever gives up or does not come back in time loses the stake. If the table is broken, everybody gets back theirs.
- A rule of the world that turns stakes off.
- **Eight ways to sit.** The two who face each other never sit alike. At the table: half turned away, leaning back with a
  foot swinging, bent over with both arms on the board, or with a foot around the leg of the stool. At a board on the floor:
  with the legs crossed, on the heels, with one knee up, or on one knee.
- Whoever waits for their turn sits back, looks at the dice, at you and around the room, and taps with a hand or a foot now
  and then.
- **Textures of 32×32**: a built-in resource pack for those who like the finer pixels of the earlier versions better. It is
  off at first; turn on “Farkle: 32×32 textures” among the resource packs of the game.

### Changed
- All things have pixels as large as those of Minecraft itself now: 16×16 on a face as large as a block, drawn anew.
- The arms and legs of everybody at a table bend like two blocks with a hinge between them. No pixel of a skin or of an
  armour is stretched at elbows and knees any more, and a sleeve stays whole down to its end.
- Shoulders, elbows, knees, hips and necks move like those of a real body and never turn further. An elbow finds its way
  around the head, the table and the knees, the hips turn with the shoulders, and the feet stay on the rail of the stool or on
  the floor, also while somebody gets up to reach a far die, sits down or leaves.
- Nobody lies down on the table for a far die any more: they bend a little, come nearer and lean on the other hand.
- Both hands hold the cup from its sides while it is shaken.
- A body at a table takes the game half the time, and the pictures of the mod take a quarter less room.
- The names of the things begin with capital letters, like those of Minecraft: “Dice Pouch”, “Lucky Die”.
- The files are named after the version, the game and the loader: `farkle-v0.3.0+mc1.21.1-fabric.jar`.

### Fixed
- A match that the opponent wins with the very first turn is over. With a goal of 1000 it could stay on the table and wait
  for a move that never came.
- The hint about putting a die into the pouch fits on narrow windows, and the notes beside the score on the page of rules
  stay inside its margin.
- The dice of the longer combinations on the page of rules no longer run into each other.
- The words on all buttons are exactly in the middle, with the same margins in the whole row.
- Whoever comes back to a lost match is no longer told about a minute when the server waits longer or shorter than that.
- Whoever sits at a board on the floor takes the pouch from their belt and no longer out of the ground.
- The pouch has a whole bottom and a whole neck: nothing shows through between them and its walls any more.
- The brass bar of the stool is no longer drawn with stretched pixels, and its rows meet at the ends.
- The pixels of all things are square and of one size: the board, the sides of the cup and the hem of the open pouch were
  a little stretched. The bands on the legs of the table and the corners of the board are brass from every side.

## [0.2.2] - 2026-12-25

### Added
- An icon in the list of mods, with a link to the page of the mod and one for reporting a problem.

### Fixed
- Whoever plays against you really touches the dice they pick and the cup they lift. A hand could stop short of a far
  die for a moment, most of all at a board on the floor. Now they lean over in time, and a shoulder follows the arm.

## [0.2.1] - 2026-12-25

### Fixed
- NeoForge: the mod loads on Minecraft 1.21.1 only. The file of 0.2.0 also let itself be loaded on 1.21.2 to 1.21.11,
  which it does not support.

## [0.2.0] - 2026-12-24

The first public release, for Minecraft 1.21.1 on Fabric and NeoForge.

### Added
- **The table and the board**: a dice table of two by two blocks, and a board to take along and put on the grass, on
  barrels or on the floor.
- **Opponents**: another player, people of Easy NPC and villagers of MCA Reborn, or Practice against a bot in an empty
  inn. Those who live in the world walk up from ten blocks away, open doors on their way, and each has a skill and a
  temper of their own.
- **Dice of one's own**: a pouch for eighteen dice and six special kinds of them, which lie in old chests.
- **Hands that do the work**: cup, dice and pouch are moved by hands that everybody around the table can see. Every
  movement begins where the last one has ended.
- **Settings** for the size of the menus, the volume, the hints and the rules of a world: press O in the menu of a match,
  or open them from the list of mods.
- English and Russian translations.

[Unreleased]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.5.0...HEAD
[0.5.0]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.2.2...v0.3.0
[0.2.2]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.2.1...v0.2.2
[0.2.1]: https://github.com/Tapacywka/farkle-minecraft/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/Tapacywka/farkle-minecraft/releases/tag/v0.2.0
