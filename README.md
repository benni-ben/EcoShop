# EcoShop

EcoShop is a static shop plugin with built-in SQLite, made for 26.2 and tested with Eaglercraft and Paper. It features admin commands, player money sending, custom shop events, gambling, money leaderboards (can be sent every x minutes), and an interactive shop GUI. GLM 5.3 was used to generate the majority of the code in this project. Testing, features, ideas, and the technical plan for the project were still made by me.

## Basic Usage

Using EcoShop is quite simple and is very easy to set up. Please make sure you have Paper or a fork of it before using.

1. Download the latest release
2. Put it in your server's plugin folder
3. Restart the server
4. Set your shop prices in shop.yml, and configure the settings with config.yml

Alternatively, you can use the default shop.yml, which will be auto-copied to the EcoShop folder, and I priced the items based on rarity, abundance, and the effort required to obtain them. The default shop should cover a lot of the game; however, some things were intentionally left out.

After this, players can run **/shop** to start buying!

## Commands 

Below is a table with all of the commands, who can use it, and what it does (the pipe | separates a command from an alternate command that does the same thing):

| **Command** | **Required Permission** | **Use** |
|---|---|---|
| /shop | none | Opens the main shop GUI. |
| /shop [category] | none | Opens the given category in the shop GUI. |
| /shop sell [item or hand or all] [amount] | none | Allows you to sell certain items without opening the GUI. |
| /sell | none | Opens up an easy-to-use menu for you to put the items you want to sell into. Returns any items that are not defined in the shop.yml. |
| /sellall | none | Sells all sellable items. |
| /sellstats [player] | none | Shows the sell stats of a given player. |
| /bal [player] \| /balance [player] | none | Shows your balance. The player argument is not required. |
| /pay [player] [amount] | none | Allows you to pay another player a given amount. |
| /baltop | none | Shows the richest players. |
| /ecoshop reload | admin | Reloads the shop and config. |
| /ecoshop [give or take or set] [player] [amount] | admin | Changes a player's money. |
| /ecoshop top | admin | Broadcasts the money leaderboard now. |

## Syntax

Since the shop syntax is pretty complex but easy to copy and change, I did not write the syntax specs. [You can find it here, though.](https://github.com/benni-ben/EcoShop/blob/main/SHOP-REFERENCE.md)

## Advanced Usage

If you would like to add even more to the shop (such as custom vanilla pets, custom paintings, custom music discs, and even more), you can follow the guide below:

### Adding Pets

In my testing, I found that LuckPerms, MCPets, ModelEngine, and MythicMobs are the best combination for creating pets. To create them, I created a pet named "Rectangle", restricted its access to users with `mcpets.access.rectangle` (which can be granted using LuckPerms), added a pets section to the shop file, and made an entry for it, which would run these commands:
```
      - 'lp user {player} permission set mcpets.access.rectangle true'
      - 'mcpets spawn rectangle {player} {checkPerm:false} -s'
      - 'broadcast &d&l{player} &7has purchased a &d&lRectangle &7from the shop!'
```
Since {player} will be replaced with the actual player name, it is used here.

### Adding Custom Paintings

To add paintings, I used ImageFrame, which lets you use either a local file or a remote image (or even an animated one) as a painting. To add your custom paintings to the shop, you need to actually create them first. You can use `/imageframe create <painting name> <url> <width> <height>` to create it. Please note that in the command, the width and height are in item frames, not pixels, so 2x2 would be 4 item frames. Also, the URL can be a local file by appending `file:///` to the beginning of the absolute file path. Then, in the shop, this command can be run to make it work:

```
      - 'imageframe get player:name combined {player}'
```

The `player` in `player:name` should be replaced with the painting creator's username, and the `name` should be replaced with the painting name. Simply putting the painting name instead of `player:name` will not work.

### Adding Custom Discs

To add custom discs, I used JukeboxExtendedReborn (aka JEXT), which allows you to get the disc and create it through a website. For me, I just used a script to automate all of this and create the shop entries for the discs. For all players to hear the disc, you should set your server to force the resource pack to be downloaded. However, since vanilla Minecraft has a remote resource pack size limit of about 250MB, I modified my Eaglercraft client to accept and cache resource packs up to 2GB, which allows for more high-fidelity music (let me know if you would like it by making an issue in the [GitHub](https://github.com/benni-ben/EcoShop)).

To get the disc, I used this command:

```
     - jukeboxextendedreborn:discgive {player} name
```

Replace `name` with the actual disc name.

### Gambling And More

[Please see the syntax for gambling and custom events.](https://github.com/benni-ben/EcoShop/blob/main/SHOP-REFERENCE.md)

## Building

This project requires Java 25 to build.
To build: `mvn clean package`
