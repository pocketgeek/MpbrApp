#!/bin/sh
# Archive the iOS app and upload it to App Store Connect (TestFlight).
#
# Run on the Mac from a real terminal — it asks for the Mac login password to unlock
# the keychain, which must happen in the same session that signs:
#   ssh -t pocketgsmacbook '~/MpbrApp/iosApp/upload-testflight.sh'
#
# Uses the Apple ID signed in to Xcode (Settings → Accounts) both for automatic
# signing (-allowProvisioningUpdates creates the distribution certificate/profile on
# first use) and for the upload. Each upload needs a new CURRENT_PROJECT_VERSION in
# iosApp.xcodeproj (kept equal to Android's versionCode), or App Store Connect rejects it.
set -eu
cd "$(dirname "$0")"

security unlock-keychain "$HOME/Library/Keychains/login.keychain-db"

rm -rf build/MPBR.xcarchive build/export
mkdir -p build

# Full xcodebuild output goes to log files; on failure, show the end of the log.
run() {
    log="$1"; shift
    if ! "$@" > "$log" 2>&1; then
        echo "FAILED — last lines of $log:"; grep -E "error:|errSec|FAILED" "$log" | tail -15
        exit 1
    fi
}

echo "== Archiving (Release, generic iOS device) — takes a few minutes..."
run build/archive.log xcodebuild archive \
    -project iosApp.xcodeproj -scheme iosApp -configuration Release \
    -destination "generic/platform=iOS" \
    -archivePath build/MPBR.xcarchive \
    -allowProvisioningUpdates

echo "== Exporting and uploading to App Store Connect..."
run build/export.log xcodebuild -exportArchive \
    -archivePath build/MPBR.xcarchive \
    -exportOptionsPlist ExportOptions.plist \
    -exportPath build/export \
    -allowProvisioningUpdates
tail -3 build/export.log

echo "== Done. The build shows up in App Store Connect → your app → TestFlight once Apple finishes processing (usually 5–30 minutes)."
