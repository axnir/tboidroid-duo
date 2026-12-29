# Changelog

What changed in tboi-recomp, before this project, is in [docs/tboi-recomp-changelog.md](docs/tboi-recomp-changelog.md).

## 0.3.6

- **Walking with the D-pad and shooting with the buttons at once** (issue #18): on the pads whose D-pad comes as an axis, which are many, pressing or letting go of any
  button also let go of the D-pad, and Isaac stopped until you pressed it again.
- **Triggers that come only as an axis**, as an Xbox pad's, stayed pressed for the game after letting go: the item worked once, and not again until another button
  was pressed.

## 0.3.5

- **Your run is safer.** Three ways to lose a run in progress are fixed:
  - The game writes the run and the progress of the save one after the other, and only continues a run with the progress it was saved with. If Android closed
    the app between the two, the run was gone. Now both take their places together, and a cut in the middle is finished the next time.
  - A run damaged by a power cut replaced the app's only copy of it when the game opened. Now there is a second copy of every save, which is not replaced by a
    damaged one, and the run comes back by itself. With Steam Cloud on, a run or a progress damaged here is
    no longer deleted or replaced there: only what the game itself has saved goes up. And if a run is lost here for good and Steam still has one, the app
    asks whether you want that one back.
  - After updating the app or importing a save, with Steam Cloud on, your run in progress goes up the first time you play it and leave, not on opening the app.
  - *Go back to the earlier run* put the old run with the progress of now. The game threw it away, and the newest one was lost too. Now its progress goes back
    with it, the app says so first, and you can undo it. *Earlier progress* and importing a save also set the run in progress aside, with its own progress.
  - A run that ended stays ended: it never comes back by itself.
- **The devil and angel chances of the panel** (issue #15) are now the game's own. The panel showed two raw numbers as the game's code gives them, and the
  second one is not the angel's chance but only a part of the sum, so it stayed at 0% when the game said otherwise. Only the number was wrong: the rooms
  were already the right ones, the same as on Windows with the same seeds. With Duality there is a single line, as in the game.
- **What you left in each room, on the panel's map** (issue #14): hearts, coins, keys, bombs, chests, items, machines and the rest, with the game's own icons
  and as its big map shows them. They go away when you pick them up, and rooms you have not seen give nothing away.
- **The panel's map, closer to the game's**: the secret rooms that the Blue Map shows were missing, an ordinary challenge room had the icon of the boss one,
  a room you left without clearing looked cleared, and in the mirror's world the rooms of both sides were mixed.
- **Shorter stutter when you enter a room** (issue #16): each time, the game unpacks the pictures of the room again. Now the game's own ones that come up
  again and again are kept, up to 16 MB, and the rest is unpacked faster. On an AYN Thor the pause goes from about 105 ms to 40; on a Galaxy A52s, from 135 to 80. The rest is the
  game's own.
- **Playing online, everybody on Android needs the same version.** From this one on, the app says when there is a newer version, with a button that goes to
  it: it asks GitHub when you open the game's *Online* menu, and it notices if a friend has another one. Rooms of another version are not shown. 0.3.4 cannot
  know: whoever has it has to update by hand (on the same wifi it does show a short notice). On the PC nothing changes: the same `winmm.dll` works.
- **Mods weigh less**: what they ask the game most often is answered faster, and each of their files is read when the game asks for it, not all of them twice as it
  opens. As it reads them while it is open, removing or updating a mod now asks to close the game first.
- **The vertices go to the GPU with each drawing** (issue #17), and no longer a piece at a time into a buffer it is still reading. It takes work off the
  processor on the devices tried, and may help on phones with a Mali GPU, which have not been tried.
- **The app's menus, ordered by what you want to do**: play together, saves, mods, picture, controls, Steam, app and help. Each row says how it is now, and what
  was in *More options* is in its own place: importing a save and earlier progress in *Saves*, the game files in *App*, and the log in *Help*.
- **With a controller, the app's notices** mark the button that is chosen, and not the whole bar it is in.
- While the game is being prepared, the left side of the app no longer turns grey with a controller.
- **With a keyboard, the arrow keys shoot.** They were taken for a controller's D-pad, and walked instead.
- **The panel comes back** when the second screen is unplugged and plugged in again.
- **Mods that need REPENTOGON** are told apart better: *External item descriptions* and *Innate Blue Map* work here and were marked as if they did not, and
  a mod whose page asks for it, but that goes on without, now says that it may not work.
- **The exported log no longer says who plays.** It had the player's name, which is the device's when they chose none, and in an online run the friends' names and
  numbers too. They are left out now, so it can be attached to an issue as it is.

## 0.3.4

- **A confirms and B goes back** (issue #10), in the app's menus and in the game's, by the letter on the button, on consoles with the buttons in Nintendo's
  places too. While you play nothing changes: each button shoots towards its own side.
- **Accept button** (issue #10), in the main menu: choose whether the button on the right or the one at the bottom accepts; the other one goes back. It goes
  by the place, whatever letters your controller has, in the app's menus at once and in the game's the next time you play. If you never touch it, it is as
  above. The drawings of the game's own menus always show A to accept.
- **A controller plugged into an AYN console**: it was taken for the console's own, with A and B, and X and Y, the other way round. Now each has its own.
- **The lower screen goes away with the game** (issue #11): when you press Home, its panel closes too, and it comes back as it was when you return.
- **Screens that are not 16:9** (issue #12): *Fill the screen*, in *More options*, uses the whole width in the menus and in big rooms, without
  stretching, as on a PC. In a normal room the sides stay dark: the game draws nothing past the walls. It is off until you turn it on, and works playing together too: nobody needs to have the same shape.
- **Steam Cloud, no more "download busy" on the PC** (issue #13): an upload cut in the middle, because the app was closed or the console slept, left the save
  busy in Steam for everybody. Now the app tells Steam when it begins and when it ends, stays awake until the save has gone up, and if it is cut all the same, it
  closes what was left open the next time it connects.
- **The console sleeps with the lid closed**: the game stopped, but its sound device stayed open and kept the processor awake, using battery.
- **Steam Cloud, uploads that Amazon refused:** Steam stores the saves in Google, Azure or Amazon, whichever it picks each time. Those that went to Amazon
  were always refused, because a header that Steam had signed was sent twice. If that happened twice in a row, the save stayed on the device until the next time.
- The dates of the saves, in the language chosen in the app.
- *Place the controls* and two short notices came in the language of the device, not in the one chosen in the app.

## 0.3.3

- **Tainted characters with your fingers** (issue #5): tap the RB paper, the sheet of marks or the bloody corner of *Who am I?*, and the RB on your
  paper in an online room. Only a controller could turn that page.
- **Playing together with touch controls** (issue #6): the buttons for the active item, the card and the bombs were those of the host, so a guest
  could only use theirs when the host carried one too. Now they are yours.
- **Sound on the AYN Thor** (issue #8): with something of the app on the lower screen, the Thor gave the game the volume of that screen, which may be at
  zero. The game now keeps the volume of the upper one.
- **A and B in the app's menus** (issue #9): on consoles with the buttons in Nintendo's places, the menus took them by their letter and the game by where
  they are. Now both go by where they are. In *Place the controls* a controller now reaches the buttons too.
- **Runs that the game cannot read** (issue #9): the game throws away a run of a character of a mod that is not installed. With the saves in Steam Cloud it
  would have been deleted there too. The app puts it back, and also keeps a copy of each run that comes from Steam.
- The page of *Saves in Steam Cloud* says that a run in progress opens only with the same mods on both sides. That is a rule of the game, on the PC too.

## 0.3.2

- **Saves in Steam Cloud** (issue #3): turn it on under *Steam account*. The newest save comes when you play and yours goes when you leave. If both have
  changed, it shows the two and you choose; what is replaced is kept in *Earlier progress*. Progress and run always travel together. Off until you turn it on.
  - A run of a newer version of the game is left where it is: an older one would throw it away.
  - If Steam does not answer, you play with what is here.
  - It is new. So far it has been tested with a simulated Steam Cloud, not with real accounts: export your saves before you turn it on (*More options*).
  - New permission: seeing whether there is a network, so as not to wait for Steam without one.
- **Importing a game some launchers have changed** (issue #4): the ones that open the game on Android may replace `isaac-ng.exe` and leave Steam's beside it. That one is
  used now. If the folder is not good, the menu says which game it has and what is missing: Repentance+, another version, or the original file.
- The app no longer has the code that read a Steam key from a file; nothing used it.

## 0.3.1

- **Repentance+ v1.9.7.22**, the update Steam put out on 24 December, can be imported. v1.9.7.20 still works: the app has what each one needs and
  picks it by itself. If you already play with v1.9.7.20 you do not have to do anything.
- To go to v1.9.7.22, import the new files over the old ones (*More options > Import files*). Saves stay, and so does a run you left halfway.
- **Playing together:** everybody in a room needs the same version of the game. Rooms of the other one are not in the list.
- TboiDroid Link, for a friend on a PC, works with both too. It has to be this new one for v1.9.7.22.

## 0.3.0

- **Security, playing together:** in 0.2.x, somebody on your own network could read what the players sent each other and throw them out of the
  room. Now it is encrypted between the players, nobody can speak for another, and what is not from the room is ignored. That is why
  0.3.0 cannot play with 0.2.x: everyone in a room has to update. If somebody nearby has another version, the game says so.
- **Rooms nearby are not missed.** The game listened for less than a second and then said there were none; on a dozing Wi-Fi, or a slow one, the answer
  came later. Now, if nobody has answered, it goes on asking for two and a half.
- **Far friends, right after going from Wi-Fi to mobile data:** the device could miss one of the two answers that tell it what network it is on, and then nobody
  found its room. Now it asks again until it has both.
- **A friend on a PC can join**, with TboiDroid Link (`pc-link/`), one file next to their game, with a step by step guide. Tried from Steam itself on
  Windows 11 and on Linux with Proton, and four in a room with an AYN Thor and a phone,
  and far away with a phone on mobile data.
- **Steam account: the achievements you earn reach it.** You approve a code in the Steam app; no password. The key is encrypted with the
  device's Keystore, left out of backups and only sent to Steam. Achievements are only ever added.
  Only for an account that has the game: any other is signed out at once and nothing of it is kept. Nobody needs it to play, or to play online.
- **Mod library** in the start menu, with what is on GameBanana. Downloads come over https from its own servers, have to be the file
  the list describes, and are opened without trusting them. Mods in a ZIP, and removing the ones you added.
- **Saves of any version of Isaac.** Those of Rebirth, Afterbirth, Afterbirth+ and Repentance can be imported too: the game has a
  converter for each, and now it is given them where it looks. Before, one of Rebirth or Afterbirth left the save unusable. And
  the menu says where the saves really are on a PC with Steam Cloud: *Steam\userdata\\<a number>\250900\remote*.
- **Copies of your progress.** Everything a save has unlocked is in one small file, and the game keeps no copy of it. Now the app does, each
  time the game opens and there is something new: the last five, and before them one for each day. *More options > Earlier progress* puts
  one back, and what was there is kept too.
- Importing or going back asks to close the game first if it is still open. It would have written over what you brought.
- Mods that need REPENTOGON, which only exists for Windows, say so in the menu.
- **Daily Run works.** In 0.2.x, going into it closed the game. Now there is the run of the day, alone or in a group, with its practice and
  its page of leaderboards. Those hold only your own runs, kept on the device: nothing is sent to Steam's.
- **Seeds, passwords and the chat can be written** without a keyboard: a line comes up when the game waits for one, with Android's own keyboard
  (on two screens, on the lower one). Seeds can be pasted. In a room, touch the paper of the chat; in a run with others, the button beside the map.
- Touching the papers of a new room for friends chose the wrong one.
- The game took today to be 1 January 1970 wherever it asks Steam for the time. It has the right date now.
- `rand()` and the checks for "is this a number" answer as on the PC, so that games on both sides stay the same.
- **Cooler, with less battery:** the game kept going over all the memory of its scripts, three times a second, to free next to nothing. Now it
  does it when there is something to free, a little in each frame. On an AYN Thor the app takes 14% less processor, and the game's own thread 22% less.
- *About* says whether the app is the one published here, and *Licenses* has the text of the license of everything that others wrote and is in the app.

Playing with your fingers, made again from the start:

- **You no longer have to lift your thumb.** Slide it to shoot the other way, from any side to any other, without a gap in between
  (a charged shot is not let go on the way). The sticks follow your thumbs wherever you put them.
- **Walking goes where you point.** It was eight directions at full speed; now it is any angle, and slower with a gentle push.
- **Buttons with what you carry on them**: the item and how charged it is, the bombs you have, the card or pill, in the game's own art,
  read from your files. The old letters are gone, except in the few menus that need them.
- **Put them where you want** (More options > Place the controls): move, resize, fade or hide each one, or swap sides if you are left-handed.
  Also there: fixed sticks and vibration.
- The page after dying can be tapped: Exit and Restart. The endings no longer have buttons drawn over them.
- Sizes are those of a thumb, not of the screen, and the controls keep clear of the camera.

## 0.2.1

- **Android 11, 12 and 12L:** the game could not be prepared after importing it ("The game could not be prepared"), whatever
  the files were. The app asked for something Android only has from 13 on. Fixed.
- The source of the translator (`translator/src`) was missing from the repository. It is there now.

## 0.2.0

- **Play together**, up to four, from the game's own Online menu, without Steam:
  - Nearby, on the same wifi or on the hotspot of one of you, with nothing to set up.
  - Far away, with a code for each friend (*Play together*, in the start menu). The two devices find each other through a
    small server (`meet/`), which only passes on where each one is; then they play directly. With mobile data it works too, unless both of you are on it.
  - Everyone needs this same version of the game and of the app. The game's players on Steam cannot be reached.
- **Playing with a finger**, on a device without a controller:
  - After starting a run by touching the menus, moving and shooting did nothing: the game was waiting for a keyboard. Fixed.
  - Touching an entry of a menu could open another one. Now it goes to the one you touch, and everything can be touched: Online,
    the pause menu, options, challenges, and yes or no. Drag to go through long lists.
  - The round buttons are out of the way in the menus, and closer to the edge on long screens.
- On phones, the start menu fits, and its background reaches the edge beside the camera.
- With many mods on (around thirty) the game no longer closes when a run begins.
- Mods with screen effects written for a desktop, such as The Sheriff, no longer break the picture.
- The lower screen shows the things of who holds the device, also when playing with others.
- Long names are whole, in every language, and item texts take fewer pages.

## 0.1.0

First version of TboiDroid Duo, built on tboi-recomp 0.3.0, for Repentance+ v1.9.7.20.

- The lower screen, in a run: map, items, stats, clock goals, item cards, bosses, second player, drawing on the map.
- The lower screen, out of a run: the completion marks of each save file while it is chosen, the character being chosen
  (what is left to beat, or how to unlock them), the diary of runs.
- What the lower screen shows is no longer drawn over the top one.
- Start menu: import from the Steam folder, languages, mods, saves, picture, touch buttons, log.
- What every collectible, trinket, card, rune and pill does, in this project's own words, in English, Spanish,
  French, German and Russian. The start menu and the lower screen speak those languages too.
- The app has none of the game's code: it translates the player's own `isaac-ng.exe` on the device, once, in a few seconds.
- Fixed against tboi-recomp: the game closing with items such as the Metronome (functions it did not have), and the
  picture drawn at 962x542, one pixel off.
- Achievements stay on with Enhanced Boss Bars and External Item Descriptions.
- The run is saved on leaving the app.
