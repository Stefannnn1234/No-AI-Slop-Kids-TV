# No AI Slop Kids TV

A tiny Android TV app for one job: **let a little kid watch real cartoons, and nothing else.**

YouTube is full of AI-generated junk aimed at toddlers. This app is a locked-down player with a short, hand-picked list of shows, played from the shows' own official channels. There is no search box, no recommendations, no "up next" from the algorithm, and no way to wander off into the rest of YouTube.

Built for a baby sister, in English and Serbian.

## What it does

- Home screen with a poster row of shows. Each poster uses a thumbnail from the show's official channel.
- Tap a show to see its episodes (thumbnail, title, length), then pick one to play.
- Language toggle between Serbian and English.
- Kid-proof player: touches are swallowed, the YouTube page can't be navigated, and Back returns to the list.
- Works with a TV remote (D-pad) and with touch.
- A parents-only multiplication question guards adding or removing shows.

## Adding shows

All of these are behind the parents-only question:

- **+ Add show**: paste a YouTube playlist or channel link, an archive.org item page, or a direct video link.
- **Import file**: load a list in the same format as `app/src/main/assets/shows.json`.
- **Online list**: host that same file somewhere public (for example a GitHub gist raw link). The app re-downloads it every time it starts, so you can change the list from anywhere without being on the same wifi.
- Share a link to the app from another app and it opens the add dialog.

## Where the shows come from

The built-in list only uses official channels run by the shows' own owners. Nothing here ships pirated or fan re-uploaded episodes, and you should only add sources you are allowed to watch.

## Install (sideload)

1. Push to this repo. GitHub Actions builds the APK (Actions tab, latest run, `KidsTV-apk` artifact).
2. Copy the APK to the TV or tablet and install it (allow "install unknown apps").
3. Open **Kids TV** from the launcher.

## Honest limitations

- Early version. It has not been fully tested on a real TV yet.
- The episode list uses YouTube's own web endpoint, which is unofficial and could stop working.
- Videos play through YouTube's embedded player, so ads and region blocks can still happen.
- The app only locks itself. The TV's own YouTube app and Play Store are still there unless you hide them with parental controls.
- Some listed shows (Power Rangers, Totally Spies, Beyblade) are not for babies.

## Build it yourself

Java, no AndroidX. minSdk 21, targetSdk 34, AGP 8.5.2, Gradle 8.7, Java 17. `gradle assembleRelease`, signed with the debug key for sideloading.
