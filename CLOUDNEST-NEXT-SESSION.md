# CloudNest: পরের সেশনে চালিয়ে যাওয়ার নোট

তারিখ: ৫ ডিসেম্বর ২০২৬

## সর্বশেষ সমস্যা ও এই সেশনের পরিবর্তন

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
