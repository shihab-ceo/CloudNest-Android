# CloudNest: পরের সেশনে চালিয়ে যাওয়ার নোট

তারিখ: ১৪ ডিসেম্বর ২০২৬

## সর্বশেষ সমস্যা ও এই সেশনের পরিবর্তন

0.3.41-এ Profile page-এ Telegram `getMe` account data থেকে লগইন করা ফোন নম্বর যোগ হয়েছে; নম্বরটি international display format-এ দেখানো হয়। App version (`BuildConfig.VERSION_NAME`) Profile page-এর একেবারে নিচের ডান কোণে থাকে। Photos gallery-র কিছু loading/display bug ব্যবহারকারী রিপোর্ট করেছেন; এগুলো পরবর্তী কাজ, এই release-এ fixed বলা হচ্ছে না। `assembleDebug` সফল; versionCode 44। APKs `android/outputs/CloudNest-0.3.41-*.apk`-এ। Live account UI পরীক্ষা বাকি; v0.3.41 GitHub pre-release-এ প্রকাশিত।

0.3.40-এ Settings-কে Language, Themes ও Profile-এর তিনটি বাটনে সাজানো হয়েছে। প্রতিটি আলাদা full-screen settings subpage; app back gesture বা উপরের Settings control মূল Settings-এ ফেরায়, subpage-এ bottom navigation থাকে না। Language page-এ বাংলা/English নির্বাচন, Themes page-এ preset ও custom accent control, Profile page-এ TDLib `getMe` থেকে Telegram profile name/username এবং profile photo (বা initials fallback) দেখানো হয়; সেখানে confirmation-সহ logout আছে। `assembleDebug` সফল; versionCode 43। APKs `android/outputs/CloudNest-0.3.40-*.apk`-এ। Live Telegram account/profile photo ও UI navigation হাতে পরীক্ষা করা বাকি; GitHub আপডেট করা হয়নি।

0.3.38-এ New Folder action-এর default white AlertDialog বদলে theme-aware custom CloudNest dialog করা হয়েছে: selected theme-এর canvas/surface/accent/text/border রং, rounded surfaces, Telegram group info card, 100-character name field/count, inline validation ও create-progress state। Theme পরিবর্তনের পর dialog পুনরায় খুললে বর্তমান theme palette পড়ে। `assembleDebug` সফল; versionCode 41। APKs `android/outputs/CloudNest-0.3.38-*.apk`-এ। Live Telegram account-এ যাচাই করা হয়নি; GitHub release আপডেট করা হয়নি।

0.3.37-এ Files home থেকে Categories ও root-level Files list সরানো হয়েছে; existing folder rows অক্ষত, কোনো remote folder/file delete বা migrate করা হয়নি। Folder list এখন নামসহ দুই-কলামের box grid, প্রথম tile `New Folder`; বাকি folder-গুলো নিচে scroll করে দেখা যাবে। Tile খুলে নাম দিলে Telegram-এ `[TGDrive]` prefix-সহ private supergroup তৈরি হয়। Folder খুললে linked chat-এর files ও folder-এর ভিতরে invite-link control থাকে; নতুন invite link join-request approval চায়। পুরোনো `[TGDrive]` broadcast channels compatibility-র জন্য তালিকায় থাকে। `assembleDebug` সফল; versionCode 40। Local APK: `android/outputs/CloudNest-0.3.37-universal-debug.apk`, `CloudNest-0.3.37-arm64-debug.apk`, `CloudNest-0.3.37-x86_64-debug.apk`. Live Telegram account-এ group creation, invite link, upload/download পরীক্ষা করা হয়নি; GitHub release আপডেট করা হয়নি।

0.3.35-এ photo viewer-এর মাঝে মাঝে blank/error হওয়ার সমস্যার জন্য ভুল local file-size rejection বাদ, failed image download-এর error callback viewer retry-তে যুক্ত, retry চলাকালে thumbnail মুছে না ফেলা, preview fallback, এবং decoder background thread থেকে UI-owned viewer map পড়ার race সরানো হয়েছে। Photos list-এর old known entries partial callback এলে ধরে রাখা হয়; Telegram channel-এর শেষ/ছোট history page-কে পূর্ণ তালিকার replacement ধরা বন্ধ করে confirmed delete event-এ শুধু মুছে যাওয়া ফাইল বাদ দেওয়া হয়। Android pause-এর সময় আটকে থাকা UI pagination flag resume-এ reset হয়, cursor না থাকলে history scan নতুন করে শুরু হয়, এবং Telegram pagination error-এ spinner পরিষ্কার হয় যাতে refresh দিয়ে আবার চেষ্টা করা যায়। VersionCode 38; `assembleDebug` সফল। Universal ও ARM64/x86_64 APK `outputs/`-এ আছে। Live Telegram account-এ যাচাই করা হয়নি।

0.3.34-এ photo viewer-এর image stage, letterbox অংশ এবং dialog window background hard-coded black থেকে নির্বাচিত theme-এর `CANVAS` color-এ বদলানো হয়েছে। Photos list-এর loaded snapshot retention, deletion routing ও resume pagination-এর 0.3.33 পরিবর্তনও এতে আছে। VersionCode 37; `assembleDebug` সফল। Universal ও ARM64/x86_64 APK `outputs/`-এ আছে।

0.3.33-এ Photos-এর পূর্ণ তালিকা মাঝে মাঝে ছোট partial snapshot দিয়ে replace হওয়ার সমস্যা ঠিক করা হয়েছে। Activity আগের `remoteFiles`-এর সঙ্গে নতুন Telegram snapshot merge করে; নিশ্চিত Telegram deletion callback-এ শুধু সংশ্লিষ্ট message সরানো হয়। ফলে page/cache callback এলে ইতিমধ্যে দেখা ছবি অদৃশ্য হয় না। Activity background/pause-এর পর Photos-এ ফিরলে canceled history scan আবার schedule হয়; history শেষ বলে state থাকলেও দ্রুত resume-এ refresh থেকে নতুন করে paging শুরু হয়। Saved Messages deletion callback এখন MainActivity পর্যন্ত পৌঁছায়। VersionCode 36.

0.3.32-এ Photos-এ কখনো ১–২টি item-এ আটকে যাওয়ার pagination root cause সংশোধন করা হয়েছে: Saved Messages refresh latest page আনলেও `oldestLoadedMessageId` পুরোনো cursor-এ থেকে যাচ্ছিল, তাই পরের older-page অনুরোধ অনেক দূরের cursor-এ গিয়ে history শেষ ধরতে পারত। `loadFiles()` এখন নতুন top-page fetch-এর আগে cursor ও `hasMoreHistory` reset করে; existing in-memory file cache দৃশ্যমান থাকে। CloudNest channel first-page refresh-এও pagination cursor reset হয়। `SwipeRefreshLayout`-এর pull threshold ও indicator target সেট করা হয়েছে; pull down করলে refresh হবে, তারপর স্বয়ংক্রিয় page loading চলবে। VersionCode 35; `assembleDebug` সফল। Universal ও ARM64/x86_64 APK `outputs/`-এ আছে।

0.3.31-এ photo viewer-এর toolbar overflow থেকে Open/Download/Share/Forward/Delete সরানো হয়েছে, কারণ এগুলো নিচের horizontal action bar-এ আছে। CloudNest-managed media হলে ⋮-তে কেবল Rename/Move-এর মতো extra action থাকে; কোনো extra না থাকলে ⋮ লুকানো থাকে। VersionCode 34; `assembleDebug` সফল। Universal ও ARM64/x86_64 APK `outputs/`-এ আছে।

0.3.29-এ photo viewer-এর ডান পাশে Download, Share, Forward ও Delete action rail ছবিটি খোলার সঙ্গে সঙ্গেই দেখা যায়; ⋮ মেনুতে ঢোকা লাগে না। বর্তমান ছবিটি multi-selection-এ থাকলে action নির্বাচিত সব ছবিতে চলে, অন্যথায় শুধু খোলা ছবিতে চলে। সরাসরি Delete সফল হলে viewer বন্ধ হয়। Viewer বন্ধ করলে Photos grid আর অকারণে পুরো rebuild হয় না; visible thumbnail load ও history pagination আবার চালু হয়। Activity resume-এ Photos history continuation নিশ্চিত করা হয়েছে। ছবির thumbnail decode-এ OOM retry যোগ, full-screen bitmap limit 16MP থেকে 8MP এবং in-memory thumbnail cache 24MiB থেকে 16MiB করা হয়েছে; swipe করার পর stale full-image decode বাদ যায়। `assembleDebug` build করা হয়েছে; বাস্তব ফোনে crash পরীক্ষা বাকি। VersionCode 32.

0.3.28-এ Photos-এর image viewer-এ ডানে/বামে swipe করে পরের/আগের ছবি দেখা যায়। ছবির toolbar-এর checkbox দিয়ে viewer থেকেই ছবি নির্বাচন করা যায়; selected state-এ Download, Share, Forward ও Delete action rail দেখা যায়। ⋮ overflow-এ আগের per-file options থাকে। Viewer-এর zoom 1x-এ থাকলে swipe paging কাজ করে, zoom করলে gesture pan/zoom-এ থাকে। ছবি বদলানোর সময় generation guard দিয়ে আগের ছবির async decode callback নতুন ছবির উপর বসা আটকানো হয়েছে। Delete সফল হলে সংশ্লিষ্ট viewer বন্ধ হয়। VersionCode 31; নতুন build local test বাকি।

সর্বশেষ `0.3.25`-এর Telegram channel pagination পরিবর্তনের পর সব ফাইল আর লোড হচ্ছিল না বলে ব্যবহারকারী আগের আচরণ ফেরত চেয়েছেন। বর্তমান source-এ ওই pagination UI পরিবর্তনগুলো ফিরিয়ে `0.3.24`-এর আচরণ রাখা হয়েছে। Install downgrade এড়াতে নতুন version `0.3.26` / code 29 করা হয়েছে, যাতে `0.3.25`-এর ওপর APK update করলে local app data ও Telegram login অক্ষত থাকে। আগের exact `0.3.24` APK `outputs/`-এ আছে।

Settings-এ নিশ্চিতকরণসহ Telegram logout যোগ হয়েছে। এটি এই ডিভাইসের TDLib session মুছে দেয়, Telegram-এর cloud files মুছে না, এবং auto-backup schedule বাতিল করে। আবার login করে Saved Messages প্রস্তুত হলে auto-backup আগে চালু থাকলে পুনরায় schedule হয়। Crash-এর নির্দিষ্ট stack trace এই সেশনে পাওয়া যায়নি, কারণ ADB daemon সংযোগ করতে পারেনি।

Backup screen-এ মোবাইল ডেটার আলাদা অনুমতি switch যোগ হয়েছে; default off থাকায় আগের Wi-Fi-only আচরণ থাকে। চালু থাকলে WorkManager Wi-Fi বা cellular network-এ ব্যাকআপ চালাতে পারে; worker প্রতিটি আপলোডের আগে ও চলাকালে অনুমতিপ্রাপ্ত network যাচাই করে এবং mobile-data বন্ধ থাকলে cellular-এ upload শুরু করে না। Network preference বদলালে scan ও watcher নতুন constraints পায়। UI-তে সম্ভাব্য operator data charge এবং চলমান upload শেষ হতে পারার কথা দেখানো হয়। বাস্তব ফোনে mobile data upload এখনো পরীক্ষা করা হয়নি।

সর্বশেষ স্ক্রিনশটে Photos grid-এর অনেক tile-এ শুধু `IMG` placeholder ছিল। এর একটি কারণ ছিল no-thumbnail fallback শুধু `cloudNestManaged` ফাইলের জন্য চালু থাকা, ফলে সাধারণ Saved Messages photo-তে সেটি চলত না। এখন Wi-Fi-তে 4 MiB পর্যন্ত image-এর fallback preview CloudNest marker ছাড়াই চেষ্টা করবে; Telegram thumbnail file থাকলে সেটি low-resolution decode হবে।

Photos feed-এ থাকা সব পাওয়া Telegram thumbnail সীমিত TDLib concurrency queue-তে ধারাবাহিকভাবে আনা ও private cache-এ রাখা হবে। Cache এখন app-এর no-backup private directory-তে, 256 MiB/90 দিনের pruning limit-সহ; আগের cache directory-র preview-ও পড়ে নতুন জায়গায় migrate হবে। Photos screen খোলা ও foreground-এ থাকলে Saved Messages history ও চেনা `[TGDrive]` channel page-গুলো স্বয়ংক্রিয়ভাবে একে একে শেষ পর্যন্ত লোড হবে; app background-এ গেলে history paging থামে। Photo callback-এ thumbnail sample করে decode করায় RAM ব্যবহার কমে।

ফোন ও emulator-এ একই installer চালাতে ABI universal APK চালু করা হয়েছে; সঙ্গে optimized ARM64/x86_64 APK-ও আছে। Live Telegram account/device-এ এখনো যাচাই করা হয়নি।

## বর্তমান source-এর গুরুত্বপূর্ণ পথ

- `android/app/src/main/java/com/cloudnest/app/MainActivity.java`
  - `buildPhotoFeed()` এখন storage boundary-তে থাকা সব image/video দেখায়; `cloudNestManaged` marker বাধ্যতামূলক নয়।
  - `isPhotoOrVideo()` MIME-এর পাশাপাশি পরিচিত image/video extension-ও দেখে।
  - `continueCategoryHistory()` Photos foreground-এ থাকলে history page স্বয়ংক্রিয়ভাবে চালিয়ে যায়; no-thumbnail ছোট image Wi-Fi fallback করতে পারে।
  - Photo preview cache no-backup private directory-তে থাকে, old preview cache read/migration-সহ।
- `android/app/src/main/java/com/cloudnest/app/TdlibClient.java`
  - `parseStorageMedia()` Telegram message type থেকে `StoredFile` বানায়। `[TGDrive]` channel media-র জন্য `cloudNestManaged=true` হওয়ার কথা।
  - `loadCloudNestFolderFiles()` প্রতি channel-এ TDLib history page আনে।
- `android/app/src/main/java/com/cloudnest/app/TelegramSession.java`
  - Saved Messages ও পরিচিত `[TGDrive]` channel files cache এবং composite chat/message key দিয়ে মেশায়।
- `android/app/src/main/java/com/cloudnest/app/AutoBackupWorker.java`
  - নির্বাচিত phone folder-এর backup নির্দিষ্ট Telegram channel-এ পাঠায়।

## এই build-এর যাচাই ও পরবর্তী হাতে-কলমে যাচাই

1. Universal APK একই package-এ arm64-v8a ও x86_64 TDLib native library বহন করে—দুটিই archive-এ যাচাই হয়েছে।
2. `assembleDebug` সফল হয়েছে। Android Studio বা বাস্তব ফোন/emulator-এ Telegram account দিয়ে install করে Photos-এ পূর্ণ তালিকা, scroll pagination, thumbnails এবং Files category speed যাচাই করতে হবে; live-account/device পরীক্ষা এই সেশনে হয়নি।
3. কোনো ভুল/অনুপস্থিত ফাইল থাকলে Telegram message content বা secrets log না করে শুধু নিরাপদ file metadata ও chat boundary তদন্ত করতে হবে।

## শেষ সফল build

Version `0.3.27` (versionCode `30`) `assembleDebug` সফল হয়েছে। এটি `0.3.24`-এর আগের loading behavior, Settings logout, এবং default-off mobile-data backup option নিয়ে এসেছে। Universal APK-তে `arm64-v8a` ও `x86_64` TDLib native library যাচাই করা হয়েছে। APK `outputs/CloudNest-0.3.27-universal-debug.apk`; আলাদা APK `outputs/CloudNest-0.3.27-arm64-debug.apk` ও `outputs/CloudNest-0.3.27-x86_64-debug.apk`। বাস্তব ফোনে install করে file loading, logout/re-login এবং Wi-Fi/cellular backup হাতে-কলমে পরীক্ষা করা বাকি।
