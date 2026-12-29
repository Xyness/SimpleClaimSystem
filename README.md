<p align="center">
  <img src="https://celestis.dev/banners/simpleclaimsystem.png" alt="SimpleClaimSystem"/>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.18+-green?style=for-the-badge&logo=minecraft" alt="Minecraft 1.18+"/>
  <img src="https://img.shields.io/badge/API-Spigot-orange?style=for-the-badge" alt="Spigot API"/>
  <img src="https://img.shields.io/github/v/release/Xyness/SimpleClaimSystem?style=for-the-badge&label=Version" alt="Version"/>
  <img src="https://img.shields.io/github/license/Xyness/SimpleClaimSystem?style=for-the-badge" alt="License"/>
  <img src="https://img.shields.io/github/actions/workflow/status/Xyness/SimpleClaimSystem/gradle.yml?style=for-the-badge&label=Build" alt="Build"/>
</p>

# SimpleClaimSystem

A chunk-based land protection plugin for Minecraft servers. Players claim, manage and set up their land from menus, and you decide what is allowed inside.

## Features

- Chunk-based claiming with multi-chunk support, radius claiming, and merging
- Fully configurable GUIs for claim management, settings, members, bans, and more
- Per-claim permissions for visitors, members, and natural events (30+ settings)
- Economy integration with Vault for claim purchasing and selling
- Map visualization via Dynmap, BlueMap, and Pl3xMap
- Bedrock Edition support through Floodgate/Geyser
- Multi-platform: built on Spigot API, fully compatible with Paper, Purpur, and Folia
- Multi-language support
- Auto-claim & auto-map modes for quick territory expansion
- Protected areas for server-managed regions
- PlaceholderAPI expansion for scoreboards and chat
- Auto-purge system for inactive player claims
- Complete API with sync and async methods for developers
- GriefPrevention migration support

## Compatibility

| Software | Version |
|:--------:|:-------:|
| [Spigot](https://www.spigotmc.org) | 1.18+ |
| [PaperMC](https://papermc.io/downloads/paper) | 1.18+ |
| [Purpur](https://purpurmc.org) | 1.18+ |
| [Folia](https://papermc.io/software/folia) | 1.18+ |

## Integrations

| Plugin | Type |
|:------:|:----:|
| [Vault](https://www.spigotmc.org/resources/vault.34315/) | Economy |
| [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/) | Placeholders |
| [GriefPrevention](https://www.spigotmc.org/resources/griefprevention.1884/) | Migration |
| [WorldGuard](https://enginehub.org/worldguard) | Region protection |
| [Dynmap](https://www.spigotmc.org/resources/dynmap.274/) | Map visualization |
| [BlueMap](https://bluemap.bluecolored.de/) | Map visualization |
| [Pl3xMap](https://modrinth.com/mod/pl3xmap) | Map visualization |
| [Floodgate](https://geysermc.org/) | Bedrock support |
| [ItemsAdder](https://www.spigotmc.org/resources/itemsadder.73355/) | Custom items |

## Installation

1. Download the latest release from [Releases](https://github.com/Xyness/SimpleClaimSystem/releases)
2. Place the JAR file in your server's `plugins/` folder
3. Restart the server
4. Configure `plugins/SimpleClaimSystem/config.yml` to your needs

The MySQL option stores the claims of one server. Several servers on the same database do not see each other's changes until they restart, and could give the same chunk twice: the console warns when it sees another server on the database.

## Building from source

**Requirements:** Java 21+, Gradle 8.9+

```bash
git clone https://github.com/Xyness/SimpleClaimSystem.git
cd SimpleClaimSystem
./gradlew shadowJar
```

The output JAR will be at `build/libs/SimpleClaimSystem-<version>.jar`.

## API usage

Add SimpleClaimSystem as a dependency via [JitPack](https://jitpack.io/#Xyness/SimpleClaimSystem):

**Gradle (Kotlin DSL):**
```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("com.github.Xyness:SimpleClaimSystem:1.13.6")
}
```

**Maven:**
```xml
<repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
</repository>

<dependency>
    <groupId>com.github.Xyness</groupId>
    <artifactId>SimpleClaimSystem</artifactId>
    <version>1.13.6</version>
    <scope>provided</scope>
</dependency>
```

**Example (sync):**
```java
SimpleClaimSystemAPI api = SimpleClaimSystemAPI_Provider.getAPI();

// Check if a chunk is claimed
boolean claimed = api.isClaimed(chunk);

// Get a player's claims
Set<Claim> claims = api.getPlayerClaims(player);

// Get claim info
String owner = api.getClaimOwnerAt(chunk);
int count = api.getAllClaimsCount();
```

**Example (async):**
```java
// Non-blocking operations with CompletableFuture
api.unclaimAsync(claim).thenAccept(success -> {
    if (success) {
        player.sendMessage("Claim removed!");
    }
});

api.addPlayerToClaimAsync(claim, "PlayerName").thenAccept(success -> {
    // Handle result
});
```

## Commands

| Command | Description | Permission |
|:-------:|:-----------:|:----------:|
| `/claim` | Claim management | `scs.command.claim` |
| `/claims` | View all claims GUI | `scs.command.claims` |
| `/unclaim` | Unclaim territory | `scs.command.unclaim` |
| `/scs` | Admin commands | `scs.admin` |
| `/protectedarea` | Protected areas management | `scs.admin` |

## SimpleClaimSystem2

[SimpleClaimSystem2](https://builtbybit.com/resources/simpleclaimsystem.92437/) is the paid edition. It adds custom roles, claims kept in sync across a network (MySQL or PostgreSQL with Redis) and a web dashboard. Its `/scs importFromV1` command imports the claims of this plugin.

## Links

- Wiki: [Documentation](https://celestis.dev/plugins/simpleclaimsystem/wiki/getting-started)
- Discord: [Join](https://discord.gg/6sRTGprM95)
- Issues: [GitHub Issues](https://github.com/Xyness/SimpleClaimSystem/issues)

## bStats

[![bStats](https://bstats.org/signatures/bukkit/SimpleCLaimSystem.svg)](https://bstats.org/plugin/bukkit/SimpleClaimSystem/21435)

## License

This project is licensed under the [MIT License](LICENSE).
