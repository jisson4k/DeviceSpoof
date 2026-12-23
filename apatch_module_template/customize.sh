#!/system/bin/sh
rel=$(uname -r)
case "$rel" in
  5.10.240-DragonHeart*) ui_print "- Kernel $rel OK" ;;
  *) abort "! This build only fits 5.10.240-DragonHeart (you have $rel)" ;;
esac
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/ctl.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/mirage_km.ko" 0 0 0644
ui_print "- Installed. Tap Action to load it once."
ui_print "- Enable boot auto-load only after a manual load works:"
ui_print "  su -c sh /data/adb/modules/mirage_km/ctl.sh autoload-on"
