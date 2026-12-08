#!/system/bin/sh
# Live-update active module payload when upgrading an already-active module so users
# only need to force-stop and relaunch Bilibili without rebooting the device.

LIVE_DIR="/data/adb/modules/bilicraft"
if [ -d "$LIVE_DIR" ] && [ "$MODPATH" != "$LIVE_DIR" ] && [ -f "$LIVE_DIR/classes.dex" ]; then
    ui_print "- Live-updating active module payload (relaunch Bilibili to apply)"
    cp -f "$MODPATH"/classes*.dex "$LIVE_DIR/" 2>/dev/null
    [ -f "$MODPATH/entrypoint" ] && cp -f "$MODPATH/entrypoint" "$LIVE_DIR/entrypoint"
    [ -f "$MODPATH/module.apk" ] && cp -f "$MODPATH/module.apk" "$LIVE_DIR/module.apk"
    [ -f "$MODPATH/module.prop" ] && cp -f "$MODPATH/module.prop" "$LIVE_DIR/module.prop"
    if [ -d "$MODPATH/packages" ]; then
        rm -rf "$LIVE_DIR/packages"
        cp -rf "$MODPATH/packages" "$LIVE_DIR/packages"
    fi
    if [ -d "$MODPATH/lib" ]; then
        rm -rf "$LIVE_DIR/lib"
        cp -rf "$MODPATH/lib" "$LIVE_DIR/lib"
        chmod -R 0755 "$LIVE_DIR/lib" 2>/dev/null
    fi
    chmod 0644 "$LIVE_DIR"/classes*.dex "$LIVE_DIR/entrypoint" "$LIVE_DIR/module.apk" "$LIVE_DIR/module.prop" 2>/dev/null
    chcon -R u:object_r:system_file:s0 "$LIVE_DIR" 2>/dev/null || true
fi
