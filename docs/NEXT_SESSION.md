# CloudNest — Next work session

## Photo retry and video controls — source added in 0.3.15

Photo opens now use the same message-keyed in-app viewer for both fresh and cached images. A cached full-size image is decoded directly for a fast first frame. If the Telegram image copy fails, CloudNest removes only the local TDLib file-cache entry and retries once; the error message becomes a tap-to-retry action if that attempt fails too. It does not delete the Saved Messages item.

The video dialog retains Media3's play/pause, seek, and skip controls and adds volume and per-window screen-brightness sliders, explicit playback-speed choices (0.5× to 2×), and FIT/ZOOM/FILL sizing. Brightness adjustments apply only while the player dialog is open.

### Required phone verification

1. Install `outputs/CloudNest-0.3.15-native-debug.apk`; tap an uncached image and confirm the preview upgrades to a sharp full-size image on the first tap.
2. Open a cached image repeatedly and confirm the exact tapped Telegram message is shown in CloudNest's viewer.
3. If an image fails, confirm it automatically retries once; tap the retry message and confirm it refetches without deleting the Telegram Saved Messages item.
4. Open a streaming video. Test volume from silent to full, brightness from low to high and confirm closing the player restores normal app brightness, all speed choices, FIT/ZOOM/FILL, seeking, and play/pause.
5. Test both a small MP4 and a larger MKV/WebM if available. Codec support still depends on Android's installed decoders.

## Media restore and video playback — source added in 0.3.14

The photo/video grid retains the encrypted last-known Telegram file index when a history response is short. Telegram can choose to return fewer messages than requested, so a short page must not replace the complete cached list. Explicit Telegram delete updates still remove deleted entries from the cache.

Completed Telegram thumbnail paths are retained in the process-level TDLib client and re-delivered when a new Activity requests the same thumbnail. This covers a preview finishing after the previous screen has been destroyed. Video tiles now keep a centered play badge over the actual thumbnail.

### Required phone verification

1. Install `outputs/CloudNest-0.3.14-native-debug.apk`, open Photos, confirm videos have a centered play badge, and confirm existing photos and videos remain listed.
2. Leave the app while thumbnails are loading, return after a short wait, and confirm the tiles fill in without restarting the app or manually refreshing.
3. Force-stop and reopen CloudNest; confirm the encrypted cached file list appears immediately and refresh gradually discovers newer Telegram messages.
4. Tap a video and confirm in-app playback starts; use the separate Download action to save the complete file.
5. Delete a Telegram Saved Messages file externally, refresh CloudNest, and confirm the delete update removes it from the encrypted index.

## Video playback flow — source added in 0.3.13

The video tap path now opens CloudNest's Media3 player and reads Telegram data through TDLib byte-range requests. The user does not have to invoke the Download action first; playback should begin as soon as the player has enough bytes, with later segments buffered on demand. The separate Download action still saves the full file explicitly.

This is byte-range streaming, so playback still transfers and temporarily caches the portions it needs. It is not an unlimited/no-network mode. Common MP4, WebM, and Matroska containers are targeted, but the device must support the video and audio codecs inside each file; no Android player can guarantee every codec.

### Required phone verification

1. Install `outputs/CloudNest-0.3.13-native-debug.apk` and tap a video not previously downloaded. Confirm the player opens and starts before the whole file finishes transferring.
2. Test a small MP4 and a large MKV/WebM if available, on Wi-Fi and mobile data.
3. Seek forward and backward, pause/resume, close during buffering, and reopen the same video.
4. Separately use Download and confirm it still saves the complete video with the chosen filename.
5. If streaming fails, check whether TDLib's local range updates advance and whether the phone supports the video's codecs. Avoid logging credentials, OTP, session data, or 2-Step Verification passwords.

## Priority: verify photo/file identity fix on device

Source fix has been applied in version 0.3.12:

- Photo viewer and pending photo downloads are keyed by Saved Messages `messageId`; TDLib `fileId` is only used to request bytes.
- Multiple message records waiting for the same TDLib file ID are all handled, rather than one overwriting another.
- Pending open/share operations retain their exact `StoredFile` in a queue keyed by download file ID.
- Full-file and preview cache entries include `chatId`, `messageId`, and `fileId`, preventing same-name or duplicate-file cache collisions.
- Single downloads retain the selected `StoredFile` through the Android save dialog.

### Required device verification

1. Build/install 0.3.12 and test several visibly different images from both Photos and Files.
2. Tap each image and confirm the exact selected image opens at full resolution; close and repeat from a cached result.
3. Long-press one image, download it, and compare the saved image to the selected thumbnail. Repeat with two selected downloads and duplicate media/name cases.
4. Test open/share/download after refresh and after loading another page of Telegram history.
5. Test videos separately and confirm playback still resolves the selected message.

Do not mark the issue fully resolved until those selected-vs-opened/saved comparisons pass on the phone. Never log authentication codes, Telegram session data, API secrets, or 2-Step Verification passwords.

