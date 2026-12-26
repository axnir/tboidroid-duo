# TboiDroid Link

[Español](README.es.md)

One file, `winmm.dll`, so that a friend who plays The Binding of Isaac: Repentance+ on a PC can be in the same room as people with
TboiDroid Duo. It is made for the versions **v1.9.7.22** and **v1.9.7.20** of the game from Steam and does nothing with any other.

## Step by step

You need Repentance+ on your own Steam account. This is done once.

**1. Open the folder of the game.** In Steam: right click on the game, *Manage*, *Browse local files*.

**2. Put `winmm.dll` in it**, from the [releases page](https://github.com/espi0207/tboidroid-duo/releases), next to `isaac-ng.exe`:

```
The Binding of Isaac Rebirth
├── isaac-ng.exe
├── winmm.dll        <- here
└── resources …
```

**3. Only on Linux or a Steam Deck:** right click on the game, *Properties*, and write this in *Launch options*:

```
WINEDLLOVERRIDES="winmm=n,b" %command%
```

**4. Start the game from Steam, as always.** If Windows asks whether the game may use the network, say yes: without that, the others
stop seeing the rooms you create after a minute. You can still join theirs.

**5. Turn your mods off**, in the *Mods* menu of the game, and start it again. With mods on, the PC version does not let you into *Online*.

**6. Everybody on the same wifi or network**, or on the hotspot of one of you. Go to *Online*, *Public match*:

| *Public match* | The rooms, with how many are in | Up to four |
|---|---|---|
| ![The Online menu of the game](../docs/duo/pc-menu.webp) | ![The list, with a room and one player of four](../docs/duo/pc-list.webp) | ![A room with a PC with Windows, one with Linux, an AYN Thor and a phone](../docs/duo/pc-room.webp) |

One creates the room (**Tab**), it does not matter who; the others choose it and go in (**Enter**). If it is not there yet, refresh the list (**Q**).
Everybody chooses a character and says they are ready (**Tab**).

The others see the name you have on Steam. For another one, write it after `name=` in `tboidroid-link.ini`, which appears in that folder, and start the game again.

### If your friend is not at home

1. Start the game once with the file in place and close it. Now there is a `tboidroid-link.ini` in the same folder. Open it with the Notepad.
2. `your_code=` is your code: send it to your friend, who adds it in TboiDroid Duo: *Play together*, *Play with far friends*, *Add a friend*.
3. Write theirs in `friends=`, with spaces between them if there are several, and save.
4. Start the game again. From here on, the same as at home. If the room is not in the list, wait a few seconds and refresh it.

Do not send anybody the line that begins with `key=`: whoever has it can pass for you.

### To go back to Steam's rooms

While the file is there, the Online menu is for TboiDroid Duo and other PCs that have it, not for the rest of Steam. Write `on=0` in
`tboidroid-link.ini`, or take `winmm.dll` away, and start the game again. The rest of the game is as always. The other files it leaves
are `tboidroid-link.ini`, `tboidroid-link.log` and `duo-player.txt`; they can be deleted.

### If something does not work

- **The list is empty:** the same wifi for everybody (not a guest network, which keeps devices apart), and TboiDroid Duo 0.3.0 or later (0.3.1 for v1.9.7.22).
- **It does not let you into *Online*:** you have mods on. Step 5.
- **It is as if the file was not there:** if there is no `tboidroid-link.log` in the folder, the game has not opened it. Look at step 2, and at step 3 on Linux.
- **Your friend cannot go in, or you separate:** everybody needs the same version of the game (v1.9.7.22 is the one Steam has now) and no mods that change how it plays.
- Still nothing: open an issue with `tboidroid-link.log`. Never the `.ini`, which has your key.

## What it does, and what it does not

- Nothing of the game or of Steam changes on the disk. In memory, it answers for the online rooms in place of Steam, and takes sines and
  logarithms from musl, so that all the games in a room get the same numbers.
- You still need the game on your own Steam account: it does not start without it, as always.
- What players send each other is encrypted, and it only listens while the game is open.
- Do not take a `winmm.dll` from anywhere else: any program of that name in the folder would be run by the game. Compare the
  SHA-256 with the one on the release page, or build it: `pc-link/build.sh`.

## Tried so far

- Started from Steam as always, with its account: on Windows 11 and on Linux with Proton 9, each with an AYN Thor and a phone, creating the room and joining it.
- Windows 11, the Windows game on Linux with Wine, an AYN Thor and a Galaxy S24 Ultra in the same room, all four on the same network: fights, shop,
  bosses and three floors, with the room created on Android and on Windows. The four games stayed the same, and the PCs at 60 frames a second.
- A PC at home, with Linux and Wine, with a phone on mobile data, each one creating the room.
- **Not yet tried:** a Steam Deck itself.
