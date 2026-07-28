# WoodyCut

Chop the bottom of a tree with an axe and the whole thing falls... trunk, branches, leaves and all. Your axe wears down one point per log, exactly as if you'd broken each one by hand. Leaves are free.

A Paper plugin for Minecraft 26.2. Server side only!

Some Notable features.

* Supports all kinds of trees.
* Supports Mangrove Roots to be cut down alongside.
* Supports all Crimson and warped trees to be cut down along with Shroom light and Wart blocks.
* Highly advanced which can determine even if multiple trees are joined.

## Install

Drop `WoodyCut-1.4.0.jar` into your `plugins/` folder and restart. That's it.

Paper 26.2 needs Java 25, so if your server is running it's already fine.

## For players

Hold **shift** while breaking to fell just the one block.

Commands available -

 `/woodycut off` - Turn felling off for yourself 
 
 `/woodycut on` - Turn it back on
 
 `/woodycut nether off` - Stop felling huge fungi in the nether
 
 `/woodycut nether on` - Allow it again 
 
 `/woodycut help` - Show all of this in game 

These are personal settings, switching yours off doesn't affect anyone else.

## For admins

`config.yml` is generated on first start and every option is commented. `/woodycut reload` applies changes.

It won't fell your builds. Player placed leaves are marked persistent by the game, and a shape without real leaves attached isn't treated as a tree, so log cabins and wooden bridges are safe.

## Building

Needs JDK 25 and Gradle 9.1+.

```
gradle wrapper
./gradlew build
```

Jar lands in `build/libs/`.

## License

MIT — fork it, change it, ship it. Just keep the copyright line.
