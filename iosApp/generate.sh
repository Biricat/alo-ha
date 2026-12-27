#!/usr/bin/env bash
# Makes the Xcode project from project.yml and this app's settings (config/app.properties, and brand/app.properties
# in a fork), then installs its libraries. Run it again after changing a setting.
set -euo pipefail
cd "$(dirname "$0")"
get() { ../config/get.sh "$1"; }
export APP_NAME="$(get app.name)" APP_ID="$(get app.id)" APP_SCHEME="$(get app.scheme)" APP_VERSION="$(get app.version)" APP_VERSION_CODE="$(get app.versionCode)"
export APP_ICONS=Aloha/Assets.xcassets
rm -rf Brand.xcassets
if [ -f ../brand/icon.png ]; then
  APP_ICONS=Brand.xcassets
  mkdir -p Brand.xcassets/AppIcon.appiconset
  # 1024 pixels and no transparency, as iPhone icons have to be.
  sips -s format jpeg -s formatOptions best -z 1024 1024 ../brand/icon.png --out Brand.xcassets/icon.jpg >/dev/null
  sips -s format png Brand.xcassets/icon.jpg --out Brand.xcassets/AppIcon.appiconset/AppIcon.png >/dev/null
  rm Brand.xcassets/icon.jpg
  cp Aloha/Assets.xcassets/Contents.json Brand.xcassets/
  cp Aloha/Assets.xcassets/AppIcon.appiconset/Contents.json Brand.xcassets/AppIcon.appiconset/
fi
export APP_PUSH="$(get push.provider)"
if [[ "$APP_PUSH" == fcm ]]; then
  [[ "$(plutil -extract BUNDLE_ID raw -o - GoogleService-Info.plist)" == "$APP_ID" ]] || {
    echo "Provide iosApp/GoogleService-Info.plist for $APP_ID" >&2
    exit 1
  }
  xcodegen --spec project-push.yml
else
  xcodegen
fi
pod install
