#!/system/bin/sh
# Copy module.apk into each installed Bilibili client's private files directory so
# hookbridge-activity can inject module resources when running under Zygisk without
# requiring a separately installed module APK.

MODULE_APK="$MODPATH/module.apk"
if [ ! -f "$MODULE_APK" ]; then
    return 0
fi

TARGET_PKGS="tv.danmaku.bili tv.danmaku.bilibilihd com.bilibili.app.in com.bilibili.app.blue"
for pkg in $TARGET_PKGS; do
    APP_DIR="/data/user/0/$pkg"
    if [ -d "$APP_DIR" ]; then
        FILES_DIR="$APP_DIR/files"
        mkdir -p "$FILES_DIR"
        DST="$FILES_DIR/bilicraft_module.apk"
        cp -f "$MODULE_APK" "$DST"
        UID_GID=$(stat -c '%u:%g' "$APP_DIR" 2>/dev/null)
        if [ -n "$UID_GID" ]; then
            chown "$UID_GID" "$FILES_DIR" "$DST" 2>/dev/null
        fi
        chmod 0644 "$DST" 2>/dev/null
        chcon -h --reference="$APP_DIR" "$DST" 2>/dev/null || restorecon "$DST" 2>/dev/null || true
    fi
done
