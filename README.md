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

## Episode filtering

Many shows point at a whole official channel, so the app filters the episode list: it drops Shorts, anything under a minute, live streams, and videos with no length. A show in the list can also have `"include"` words (keep only titles containing one of them) and `"exclude"` words (drop titles containing any), for example `"include": ["tom & jerry", "scooby"]`. If a rule would leave a show with nothing, it is ignored for that show. The episodes you see are exactly the ones that play, in that order.

## Where the shows come from

The built-in list only uses official channels run by the shows' own owners. Nothing here ships pirated or fan re-uploaded episodes, and you should only add sources you are allowed to watch.

## Platforms

- **Android TV, Android phones and tablets**: the `app/` folder. One APK works on all of them: remote (D-pad) on TV, touch on phones and tablets.
- **iPhone and iPad (iOS / iPadOS)**: the `ios/` folder. A native SwiftUI app. On iOS and iPadOS 26 and later it uses Apple's Liquid Glass. On iOS 17 and 18 it falls back to a frosted material.

- **Mac**: the same `ios/` app, built as a Mac app (Mac Catalyst) for Apple Silicon Macs. Handy for testing on a computer.

Same show list, same parents-only gate, same episode lists on every platform.

## Install (sideload)

**Android:** open the Actions tab, run "Build APK", download the `KidsTV-apk` artifact, copy the APK to the device and install it (allow "install unknown apps"). Open **Kids TV** from the launcher.

**iPhone / iPad:** open the Actions tab, run "Build iOS", download the `KidsTV-ipa` artifact. The .ipa is unsigned, so install it with a sideloading tool that signs it with your own Apple ID (for example AltStore or Sideloadly). Free Apple IDs need re-signing every 7 days.

**Mac:** open the Actions tab, run "Build Mac", download the `KidsTV-mac` artifact and unzip it. The app is ad-hoc signed, not notarized, so macOS will block the first launch. Either right-click the app and choose Open, or run `xattr -cr KidsTV.app` in Terminal first. Apple Silicon only.

On iPhone and iPad, turn on **Guided Access** (Settings > Accessibility) so a child can't leave the app.

## Honest limitations

- Early version. It has not been fully tested on a real TV yet.
- The episode list uses YouTube's own web endpoint, which is unofficial and could stop working.
- Videos play through YouTube's embedded player, so ads and region blocks can still happen.
- The app only locks itself. The TV's own YouTube app and Play Store are still there unless you hide them with parental controls.
- Some listed shows (Power Rangers, Totally Spies, Beyblade) are not for babies.

## Build it yourself

Java, no AndroidX. minSdk 21, targetSdk 34, AGP 8.5.2, Gradle 8.7, Java 17. `gradle assembleRelease`, signed with the debug key for sideloading.

## Legal

**Not affiliated.** This is an independent, non-commercial hobby project. It is not affiliated with, endorsed by or sponsored by YouTube, Google, or the owner of any show, character, channel or brand mentioned or shown in it.

**I don't own any of the shows.** All shows, characters, names, logos, thumbnails and videos are the property of their respective owners and are used here only to identify them. All trademarks and copyrights belong to those owners.

**No content is hosted or distributed.** This repository contains only the app's source code and a list of links to official channels and playlists. It contains no video files, no thumbnails and no artwork. Videos are streamed on the viewer's device through YouTube's official embedded player, under YouTube's [Terms of Service](https://www.youtube.com/t/terms) and the channel owners' own settings. Thumbnails are loaded from YouTube at runtime and are not stored in this repo. If a channel owner disables embedding or removes a video, it simply stops playing.

**Official sources only.** The built-in list only links to channels and playlists published by the rights holders themselves. Please do not use the "Add show", "Import file" or "Online list" features to add pirated, leaked or unauthorised re-uploads. What you add yourself is your own responsibility.

**Personal use.** Meant for private, non-commercial use at home by a family. Don't use it to publicly perform, redistribute or monetise anyone's content, and don't strip or hide ads or otherwise work around the platform's rules.

**Takedowns.** If you are a rights holder and want a show or link removed from the built-in list, open an issue on this repository and it will be removed.

**No warranty, and not legal advice.** The software is provided "as is", without warranty of any kind (see the MIT License in `LICENSE`). The MIT License covers only the code written for this app, not any third-party show, name, logo or video. Nothing here is legal advice. Laws differ by country, so check the rules where you live.
