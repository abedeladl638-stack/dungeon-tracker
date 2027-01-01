DUNGEON TRACKER (Fabric, client side)

Check your server allows this mod before using it.

BUILD (on a computer)
1. Install Java 25 (JDK), for example from adoptium.net.
2. Unzip this file.
3. Open the folder for your version: mc-1.21.11 or mc-26.4.
4. Open a terminal in that folder.
   Windows:     .\gradlew.bat build
   Mac/Linux:   bash gradlew build
   The first build downloads a lot and can take several minutes.
5. The mod is in build/libs. Use the .jar (not one ending in -sources).

INSTALL
Put the .jar and the Fabric API .jar for your Minecraft version in your mods folder.

IN GAME
Right Shift or /dungeons menu   open the menu
/dungeons               show your counts
/dungeons hud           hide or show the on-screen counter
/dungeons final <name>  mark a boss as a final boss (copy the name exactly)
/dungeons command <text>  set the command run after a final boss
/dungeons delay <ticks>   wait before running it (20 ticks = 1 second, default 40)
/dungeons auto            turn the auto command on or off (starts off)
/dungeons stats           runs, best and average time for each dungeon
/dungeons drops           your drops from all dungeons
/dungeons drops <name>    drops from one dungeon, e.g. arctic nightmare

A run is timed from the DUNGEON start message to the final boss. Mark a dungeon's
final boss before timing it. The path of your best run is saved (not drawn yet).

Counts and settings are saved in .minecraft/config/dungeontracker and stay after
you close the game.

Akhet, the Buried Sovereign is already set as a final boss. Other bosses show as
"(mini boss)" until you mark them. Their earlier kills then count as runs.

CREDITS AND CAPSULES (not counted yet)
After a final boss, 30 seconds of chat is saved to
.minecraft/config/dungeontracker/reward-log.txt
It can include private messages, so remove those before sharing it.
