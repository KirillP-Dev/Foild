# Foild

Shows Magic: The Gathering cards in their foil printing, with a shine that moves as you tilt them. It comes as an Android app and as a Chrome extension for [Scryfall](https://scryfall.com).

- `app`: the Android app
- `extension`: the Chrome extension
- `shared`: the foils, masks and rules that both use

## Build

- **App:** open the folder in Android Studio and press Run, or run `./gradlew assembleDebug`. It needs Android 8.0 or later.
- **Extension:** run `extension/build.sh`. [Its README](extension/README.md) says how to install it.

The logos on embossed Jurassic World and Dungeons & Dragons cards aren't included, so those cards are shown without them.

## License

You may use, change and share Foild for free for any noncommercial purpose, under the [PolyForm Noncommercial License 1.0.0](LICENSE.md). Pass on that license and the line in [NOTICE](NOTICE) with it.

The license doesn't cover the names, symbols and artwork of Wizards of the Coast, or the shapes from the [Mana font](https://github.com/andrewgioia/mana) by Andrew Gioia (MIT). Foild is not made or endorsed by Wizards of the Coast.
