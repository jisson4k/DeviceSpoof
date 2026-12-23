#!/system/bin/sh
# Record the real kernel release at install time and check the kernel against it.
# A loaded mirage_km can spoof uname -r; the saved value lets a reinstall still
# see the true kernel instead of the spoofed one.
STATE=/data/adb/mirage_km
WANT=5.10.240-DragonHeart
rel=$(cat $STATE/true_release 2>/dev/null)
if [ -z "$rel" ]; then rel=$(uname -r); fi
case "$rel" in
  $WANT*) ui_print "- Kernel $rel OK"
          mkdir -p $STATE
          [ -s $STATE/true_release ] || echo "$rel" > $STATE/true_release ;;
  *) abort "! This build only fits $WANT (you have $rel)" ;;
esac
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/ctl.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/mirage_km.ko" 0 0 0644
ui_print "- Installed. Tap Action to load it once."
ui_print "- Enable boot auto-load only after a manual load works:"
ui_print "  su -c sh /data/adb/modules/mirage_km/ctl.sh autoload-on"
